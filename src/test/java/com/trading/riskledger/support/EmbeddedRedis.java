package com.trading.riskledger.support;

import redis.embedded.RedisServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;

/**
 * 【職責】替 Redis Hold 測試啟停一個真的 redis-server 程序（embedded-redis jar 內附執行檔）。
 * <p>【技巧】先向 OS 要一個空閒埠再啟動，避免和本機 6379／docker 6380 撞埠；只綁 127.0.0.1，
 * Windows 不會跳防火牆詢問；{@code save ""} 關掉 RDB 落盤，不在工作目錄留 dump.rdb。
 * <p>【概念】Lua 腳本的原子性是 Redis 伺服器的保證，用假物件測不出來，所以要真伺服器；
 * 但不靠 Docker，{@code check} 在沒有 Docker Desktop 的機器也能跑。
 */
public final class EmbeddedRedis implements AutoCloseable {

    private final RedisServer server;
    private final int port;

    private EmbeddedRedis(RedisServer server, int port) {
        this.server = server;
        this.port = port;
    }

    /**
     * 在空閒埠啟動 redis-server，回傳後即可連線。
     */
    public static EmbeddedRedis start() {
        int port = freePort();
        try {
            RedisServer server = RedisServer.newRedisServer()
                    .port(port)
                    .bind("127.0.0.1")
                    .setting("save \"\"")
                    .setting("appendonly no")
                    .build();
            server.start();
            return new EmbeddedRedis(server, port);
        } catch (IOException e) {
            throw new UncheckedIOException("embedded redis failed to start on port " + port, e);
        }
    }

    public int port() {
        return port;
    }

    @Override
    public void close() {
        try {
            server.stop();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
