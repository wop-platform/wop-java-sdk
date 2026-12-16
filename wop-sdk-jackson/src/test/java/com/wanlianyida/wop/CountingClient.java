package com.wanlianyida.wop;

import com.wanlianyida.wop.crypto.AlgorithmSuite;

import java.util.concurrent.atomic.AtomicInteger;

public final class CountingClient {

    private final AtomicInteger clockReads = new AtomicInteger();
    private final AtomicInteger nonceReads = new AtomicInteger();
    private final WopClient client;

    public CountingClient(String suite, String merchantPrivateKey, String platformPublicKey) {
        this.client = new WopClient(
                new WopClient.Config("app_001", AlgorithmSuite.parse(suite), merchantPrivateKey, platformPublicKey, 1800),
                () -> {
                    clockReads.incrementAndGet();
                    return 1_758_900_000_000L;
                },
                () -> {
                    nonceReads.incrementAndGet();
                    return "0123456789abcdef0123456789abcdef";
                });
    }

    public WopClient client() {
        return client;
    }

    public int clockReads() {
        return clockReads.get();
    }

    public int nonceReads() {
        return nonceReads.get();
    }
}
