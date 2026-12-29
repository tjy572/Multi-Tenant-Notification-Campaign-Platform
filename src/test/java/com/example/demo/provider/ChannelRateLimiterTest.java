package com.example.demo.provider;

import com.example.demo.enums.Channel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChannelRateLimiterTest {

    private ChannelRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        rateLimiter = new ChannelRateLimiter();
    }

    // Test 1: First request is allowed
    @Test
    void shouldAllowFirstRequest() {

        assertTrue(rateLimiter.tryAcquire(Channel.EMAIL));
    }

    // Test 2: Allow exactly 100 EMAIL requests
    @Test
    void shouldAllowOneHundredEmailRequests() {

        for (int i = 0; i < 100; i++) {
            assertTrue(rateLimiter.tryAcquire(Channel.EMAIL));
        }
    }

    // Test 3: Reject the 101st EMAIL request
    @Test
    void shouldRejectEmailRequestAboveLimit() {

        for (int i = 0; i < 100; i++) {
            rateLimiter.tryAcquire(Channel.EMAIL);
        }

        assertFalse(rateLimiter.tryAcquire(Channel.EMAIL));
    }

    // Test 4: Reject the 101st SMS request
    @Test
    void shouldRejectSmsRequestAboveLimit() {

        for (int i = 0; i < 100; i++) {
            assertTrue(rateLimiter.tryAcquire(Channel.SMS));
        }

        assertFalse(rateLimiter.tryAcquire(Channel.SMS));
    }

    // Test 5: Reject the 101st PUSH request
    @Test
    void shouldRejectPushRequestAboveLimit() {

        for (int i = 0; i < 100; i++) {
            assertTrue(rateLimiter.tryAcquire(Channel.PUSH));
        }

        assertFalse(rateLimiter.tryAcquire(Channel.PUSH));
    }

    // Test 6: Each channel has an independent limit
    @Test
    void shouldMaintainIndependentChannelLimits() {

        for (int i = 0; i < 100; i++) {
            assertTrue(rateLimiter.tryAcquire(Channel.EMAIL));
        }

        assertFalse(rateLimiter.tryAcquire(Channel.EMAIL));

        assertTrue(rateLimiter.tryAcquire(Channel.SMS));
        assertTrue(rateLimiter.tryAcquire(Channel.PUSH));
    }

    // Test 7: All channels can accept 100 requests each
    @Test
    void shouldAllowThreeHundredRequestsAcrossChannels() {

        for (Channel channel : Channel.values()) {

            for (int i = 0; i < 100; i++) {
                assertTrue(rateLimiter.tryAcquire(channel));
            }

            assertFalse(rateLimiter.tryAcquire(channel));
        }
    }
}
