package com.hft.bitfinexconnector;

import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.net.ssl.SSLException;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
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
import org.agrona.ErrorHandler;
import org.agrona.concurrent.EpochClock;
import org.agrona.concurrent.UnsafeBuffer;
import org.agrona.concurrent.ringbuffer.RingBuffer;

public final class BitfinexWebSocket implements WebSocket.Listener {

    private static final UnsafeBuffer EMPTY = new UnsafeBuffer(new byte[0]);
    private static final int HTTPS_PORT = 443;
    // https://github.com/netty/netty/blob/4.1/example/src/main/java/io/netty/example/http/websocketx/client/WebSocketClient.java
    private static final int HANDSHAKE_RESPONSE_LENGTH = 8192;

    private final RingBuffer ringBuffer;
    private final Supplier<List<String>> openMessages;
    private final AtomicBoolean reconnectRequested;
    private final EpochClock clock;
    private final URI uri;
    private final Duration reconnectDelay;
    private final ErrorHandler errorHandler;
    private final Runnable messageDropped;
    private final SslContext sslContext;
    private final UnsafeBuffer message = new UnsafeBuffer(0, 0);
    private final byte[] staging;
    private EventLoopGroup group;
    private Bootstrap bootstrap;
    private volatile Channel channel;
    private volatile boolean stopped;
    private volatile long lastMessageTime;

    public BitfinexWebSocket(
            RingBuffer ringBuffer,
            Supplier<List<String>> openMessages,
            AtomicBoolean reconnectRequested,
            EpochClock clock,
            URI uri,
            Duration reconnectDelay,
            ErrorHandler errorHandler,
            Runnable messageDropped) {
        this.ringBuffer = Objects.requireNonNull(ringBuffer, "ringBuffer");
        this.openMessages = Objects.requireNonNull(openMessages, "openMessages");
        this.reconnectRequested = Objects.requireNonNull(reconnectRequested, "reconnectRequested");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.uri = Objects.requireNonNull(uri, "uri");
        this.reconnectDelay = Objects.requireNonNull(reconnectDelay, "reconnectDelay");
        this.errorHandler = Objects.requireNonNull(errorHandler, "errorHandler");
        this.messageDropped = Objects.requireNonNull(messageDropped, "messageDropped");
        this.sslContext = createSslContext();
        this.staging = new byte[ringBuffer.maxMsgLength()];
        this.lastMessageTime = clock.time();
    }

    private static SslContext createSslContext() {
        try {
            return SslContextBuilder.forClient().build();
        } catch (SSLException e) {
            throw new UncheckedIOException(e);
        }
    }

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

    private void initPipeline(SocketChannel socketChannel) {
        socketChannel.pipeline().addLast(
                sslContext.newHandler(socketChannel.alloc(), uri.getHost(), port()),
                new HttpClientCodec(),
                new HttpObjectAggregator(HANDSHAKE_RESPONSE_LENGTH),
                new WebSocketClientProtocolHandler(handshakeConfig()),
                new WebSocketFrameAggregator(ringBuffer.maxMsgLength()),
                new FrameHandler());
    }

    private WebSocketClientProtocolConfig handshakeConfig() {
        return WebSocketClientProtocolConfig.newBuilder()
                .webSocketUri(uri)
                .version(WebSocketVersion.V13)
                .maxFramePayloadLength(ringBuffer.maxMsgLength())
                .build();
    }

    private int port() {
        return uri.getPort() == -1 ? HTTPS_PORT : uri.getPort();
    }

    public void stop() {
        stopped = true;
        WebSocket current = webSocket;
        if (current != null) {
            current.abort();
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        this.webSocket = webSocket;
        if (stopped) {
            webSocket.abort();
            return;
        }
        resetMessage();
        reconnectRequested.set(false);
        writeEvent(BitfinexRecordType.CONNECTED);
        for (String text : openMessages.get()) {
            webSocket.sendText(text, true);
        }
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        if (reconnectRequested.getAndSet(false)) {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "reconnect requested");
        }
        append(data);
        if (last) {
            lastMessageTime = clock.time();
            if (messageTooLong || !ringBuffer.write(BitfinexRecordType.MESSAGE, message, 0, messageLength)) {
                messageDropped.run();
            }
            resetMessage();
        }
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        reconnect(new IllegalStateException("Closed by Bitfinex: " + statusCode + " " + reason));
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        reconnect(error);
    }

    public boolean isConnected() {
        return webSocket != null && !stopped;
    }

    public double idleSeconds() {
        return (clock.time() - lastMessageTime) / 1000.0;
    }

    private void append(CharSequence data) {
        if (messageTooLong) {
            return;
        }
        int length = data.length();
        if (messageLength + length > message.capacity()) {
            messageTooLong = true;
            return;
        }
        for (int i = 0; i < length; i++) {
            char c = data.charAt(i);
            message.putByte(messageLength++, c < 128 ? (byte) c : NON_ASCII);
        }
    }

    private void resetMessage() {
        messageLength = 0;
        messageTooLong = false;
    }

    private void writeEvent(int recordType) {
        if (!ringBuffer.write(recordType, EMPTY, 0, 0)) {
            messageDropped.run();
        }
    }

    private void connect() {
        httpClient.newWebSocketBuilder().buildAsync(uri, this)
                .whenComplete((ignored, failure) -> {
                    if (failure != null) {
                        reconnect(failure instanceof CompletionException && failure.getCause() != null
                                ? failure.getCause()
                                : failure);
                    }
                });
    }

    private void reconnect(Throwable cause) {
        WebSocket previous = webSocket;
        webSocket = null;
        if (stopped) {
            return;
        }
        if (previous != null) {
            writeEvent(BitfinexRecordType.DISCONNECTED);
        }
        errorHandler.onError(new IllegalStateException("Bitfinex websocket closed", cause));
        reconnectExecutor.execute(this::reconnectIfRunning);
    }

    private void reconnectIfRunning() {
        if (!stopped) {
            connect();
        }
    }

    private final class FrameHandler extends SimpleChannelInboundHandler<TextWebSocketFrame> {

        @Override
        public void userEventTriggered(ChannelHandlerContext context, Object event) {
            if (event != WebSocketClientProtocolHandler.ClientHandshakeStateEvent.HANDSHAKE_COMPLETE) {
                context.fireUserEventTriggered(event);
                return;
            }
            if (stopped) {
                context.close();
                return;
            }
            channel = context.channel();
            reconnectRequested.set(false);
            writeEvent(BitfinexRecordType.CONNECTED);
            for (String text : openMessages.get()) {
                context.write(new TextWebSocketFrame(text));
            }
            context.flush();
        }

        @Override
        protected void channelRead0(ChannelHandlerContext context, TextWebSocketFrame frame) {
        }
    }
}
