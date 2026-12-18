package org.pvpcore.features.teleport;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestManagerTest {

    @Test
    void peekForReturnsTheNewestLiveRequestWithoutConsumingIt() {
        RequestManager requests = new RequestManager();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        requests.submit(first, target, RequestManager.Type.TO_TARGET, 1_000, 60_000);
        requests.submit(second, target, RequestManager.Type.TARGET_HERE, 2_000, 60_000);

        Optional<RequestManager.Request> peeked = requests.peekFor(target, 3_000);

        assertTrue(peeked.isPresent());
        assertEquals(second, peeked.get().sender());
        assertEquals(second, requests.peekFor(target, 3_000).orElseThrow().sender(),
                "peeking must not remove the request");
        assertEquals(second, requests.takeFor(target, 3_000).orElseThrow().sender());
        assertEquals(first, requests.peekFor(target, 3_000).orElseThrow().sender(),
                "only the taken request is removed");
    }
}
