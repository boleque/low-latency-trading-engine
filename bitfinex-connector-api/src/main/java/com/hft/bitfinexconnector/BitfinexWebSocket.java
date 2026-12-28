package com.hft.bitfinexconnector;

import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.net.ssl.SSLException;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketClientProtocolConfig;
import io.netty.handler.codec.http.websocketx.WebSocketClientProtocolHandler;
import io.netty.handler.codec.http.websocketx.WebSocketFrameAggregator;
import io.netty.handler.codec.http.websocketx.WebSocketVersion;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import org.agrona.DirectBuffer;
import org.agrona.ErrorHandler;
import org.agrona.MutableDirectBuffer;
import org.agrona.concurrent.EpochClock;
import org.agrona.concurrent.MessageHandler;
import org.agrona.concurrent.UnsafeBuffer;
import org.agrona.concurrent.ringbuffer.RingBuffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hft.exchangeconnector.ExchangeWebSocket;

import static com.hft.bitfinexconnector.BitfinexRecordType.MESSAGE;

public final class BitfinexWebSocket implements ExchangeWebSocket {

    private static final Logger LOGGER = LoggerFactory.getLogger(BitfinexWebSocket.class);
    private static final UnsafeBuffer EMPTY = new UnsafeBuffer(new byte[0]);
    private static final int HTTPS_PORT = 443;
    // https://github.com/netty/netty/blob/4.1/example/src/main/java/io/netty/example/http/websocketx/client/WebSocketClient.java
    private static final int HANDSHAKE_RESPONSE_LENGTH = 8192;

    private final URI uri;
    private final Duration reconnectDelay;
    private final SslContext sslContext;
    private final Supplier<List<String>> onConnectMessages;
    private final AtomicBoolean reconnectRequested;
    private final EpochClock clock;
    private final ErrorHandler errorHandler;
    private EventLoopGroup group;
    private Bootstrap bootstrap;
    private volatile Channel channel;
    private volatile boolean stopped;

    private final RingBuffer inboundRingBuffer;
    private final UnsafeBuffer inboundView = new UnsafeBuffer(0, 0);
    private final Runnable messageDropped;
    private volatile long lastMessageTime;

    private final RingBuffer outboundRingBuffer;
    private final UnsafeBuffer outboundView = new UnsafeBuffer(0, 0);
    private final AtomicBoolean outboundDrainScheduled = new AtomicBoolean();
    private final Runnable outboundDrainTask = this::drainOutbound;
    private final MessageHandler outboundFrameWriter = this::writeOutboundFrame;
    private final MessageHandler outboundDiscarder = (type, buffer, index, length) -> { };

    public BitfinexWebSocket(
            RingBuffer inboundRingBuffer,
            RingBuffer outboundRingBuffer,
            Supplier<List<String>> onConnectMessages,
            AtomicBoolean reconnectRequested,
            EpochClock clock,
            URI uri,
            Duration reconnectDelay,
            ErrorHandler errorHandler,
            Runnable messageDropped) {
        this.inboundRingBuffer = Objects.requireNonNull(inboundRingBuffer, "inboundRingBuffer");
        this.outboundRingBuffer = Objects.requireNonNull(outboundRingBuffer, "outboundRingBuffer");
        this.onConnectMessages = Objects.requireNonNull(onConnectMessages, "onConnectMessages");
        this.reconnectRequested = Objects.requireNonNull(reconnectRequested, "reconnectRequested");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.uri = Objects.requireNonNull(uri, "uri");
        this.reconnectDelay = Objects.requireNonNull(reconnectDelay, "reconnectDelay");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        this.messageDropped = Objects.requireNonNull(messageDropped, "messageDropped");
        this.sslContext = createSslContext();
        this.lastMessageTime = clock.time();
    }

    private static SslContext createSslContext() {
        try {
            return SslContextBuilder.forClient().build();
        } catch (SSLException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void start() {
        lastMessageTime = clock.time();
        group = new NioEventLoopGroup(1);
        bootstrap = new Bootstrap()
                .group(group)
                .channel(NioSocketChannel.class)
                .handler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel socketChannel) {
                        initPipeline(socketChannel);
                    }
                });
        connect();
    }

    @Override
    public void stop() {
        stopped = true;
        group.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
    }

    @Override
    public boolean isConnected() {
        return channel != null;
    }

    @Override
    public double idleSeconds() {
        return (clock.time() - lastMessageTime) / 1000.0;
    }

    private void connect() {
        bootstrap.connect(uri.getHost(), port()).addListener((ChannelFutureListener) future -> {
            if (future.isSuccess() || stopped) {
                return;
            }
            errorHandler.onError(new IllegalStateException("Bitfinex websocket connect failed", future.cause()));
            scheduleReconnect();
        });
    }

    private void scheduleReconnect() {
        group.schedule(this::reconnectIfRunning, reconnectDelay.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void reconnectIfRunning() {
        if (!stopped) {
            LOGGER.info("Bitfinex websocket reconnecting: {}", uri);
            connect();
        }
    }

    private void initPipeline(SocketChannel socketChannel) {
        socketChannel.pipeline().addLast(
                sslContext.newHandler(socketChannel.alloc(), uri.getHost(), port()),
                new HttpClientCodec(),
                new HttpObjectAggregator(HANDSHAKE_RESPONSE_LENGTH),
                new WebSocketClientProtocolHandler(handshakeConfig()),
                new WebSocketFrameAggregator(inboundRingBuffer.maxMsgLength()),
                new ChannelEventHandler());
    }

    private WebSocketClientProtocolConfig handshakeConfig() {
        return WebSocketClientProtocolConfig.newBuilder()
                .webSocketUri(uri)
                .version(WebSocketVersion.V13)
                .maxFramePayloadLength(inboundRingBuffer.maxMsgLength())
                .build();
    }

    private int port() {
        return uri.getPort() == -1 ? HTTPS_PORT : uri.getPort();
    }

    private void onHandshakeComplete(ChannelHandlerContext context) {
        if (stopped) {
            context.close();
            return;
        }
        channel = context.channel();
        LOGGER.info("Bitfinex websocket connected: {}", uri);
        reconnectRequested.set(false);
        writeInboundEvent(BitfinexRecordType.CONNECTED);
        for (String text : onConnectMessages.get()) {
            context.write(new TextWebSocketFrame(text));
        }
        context.flush();
    }

    private void onDisconnected() {
        Channel previous = channel;
        channel = null;
        discardOutbound();
        if (stopped) {
            return;
        }
        if (previous != null) {
            writeInboundEvent(BitfinexRecordType.DISCONNECTED);
        }
        errorHandler.onError(new IllegalStateException("Bitfinex websocket closed"));
        scheduleReconnect();
    }

    private void onChannelError(ChannelHandlerContext context, Throwable cause) {
        errorHandler.onError(cause);
        context.close();
    }

    private void onInboundFrame(ChannelHandlerContext context, TextWebSocketFrame frame) {
        if (reconnectRequested.getAndSet(false)) {
            context.close();
        }
        lastMessageTime = clock.time();
        ByteBuf content = frame.content();
        if (!inboundRingBuffer.write(MESSAGE, wrapInboundFrame(content), 0, content.readableBytes())) {
            messageDropped.run();
        }
    }

    private UnsafeBuffer wrapInboundFrame(ByteBuf content) {
        if (!content.hasMemoryAddress()) {
            throw new IllegalStateException("Frame buffer has no memory address");
        }
        inboundView.wrap(content.memoryAddress() + content.readerIndex(), content.readableBytes());
        return inboundView;
    }

    private void writeInboundEvent(int recordType) {
        if (!inboundRingBuffer.write(recordType, EMPTY, 0, 0)) {
            messageDropped.run();
        }
    }

    @Override
    public boolean send(DirectBuffer buffer, int offset, int length) {
        Channel current = channel;
        if (current == null || !outboundRingBuffer.write(MESSAGE, buffer, offset, length)) {
            return false;
        }
        if (outboundDrainScheduled.compareAndSet(false, true)) {
            current.eventLoop().execute(outboundDrainTask);
        }
        return true;
    }

    private void drainOutbound() {
        outboundDrainScheduled.set(false);
        Channel current = channel;
        if (current == null) {
            discardOutbound();
            return;
        }
        int written = 0;
        int read;
        while ((read = outboundRingBuffer.read(outboundFrameWriter)) > 0) {
            written += read;
        }
        if (written > 0) {
            current.flush();
        }
    }

    private void writeOutboundFrame(int type, MutableDirectBuffer buffer, int index, int length) {
        ByteBuf content = channel.alloc().directBuffer(length);
        outboundView.wrap(content.memoryAddress(), length);
        outboundView.putBytes(0, buffer, index, length);
        content.writerIndex(length);
        channel.write(new TextWebSocketFrame(content), channel.voidPromise());
    }

    private void discardOutbound() {
        while (outboundRingBuffer.read(outboundDiscarder) > 0) {
        }
    }

    private final class ChannelEventHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {

        @Override
        public void userEventTriggered(ChannelHandlerContext context, Object event) {
            if (event != WebSocketClientProtocolHandler.ClientHandshakeStateEvent.HANDSHAKE_COMPLETE) {
                context.fireUserEventTriggered(event);
                return;
            }
            onHandshakeComplete(context);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext context, TextWebSocketFrame frame) {
            onInboundFrame(context, frame);
        }

        @Override
        public void channelInactive(ChannelHandlerContext context) {
            onDisconnected();
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
            onChannelError(context, cause);
        }
    }
}
