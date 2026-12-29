package com.example.budgetapp.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class LedgerChangeBusTest {

    @Test
    public void publishUpdatesRevisionAndNotifiesListener() {
        LedgerChangeBus.setDispatcher(Runnable::run);
        final List<LedgerChangeEvent> received = new ArrayList<>();
        LedgerChangeBus.Listener listener = received::add;
        try {
            LedgerChangeBus.addListener(listener);
            long before = LedgerChangeBus.getRevision();

            LedgerChangeBus.publish(LedgerChangeEvent.TRANSACTION);

            assertEquals(before + 1, LedgerChangeBus.getRevision());
            assertEquals(LedgerChangeEvent.TRANSACTION, LedgerChangeBus.getLastEvent());
            assertEquals(1, received.size());
            assertEquals(LedgerChangeEvent.TRANSACTION, received.get(0));

            LedgerChangeBus.publish(null);
            assertEquals(before + 1, LedgerChangeBus.getRevision());
            assertEquals(1, received.size());
        } finally {
            LedgerChangeBus.removeListener(listener);
            LedgerChangeBus.setDispatcher(null);
        }
    }

    @Test
    public void removedListenerStopsReceivingEvents() {
        LedgerChangeBus.setDispatcher(Runnable::run);
        final List<LedgerChangeEvent> received = new ArrayList<>();
        LedgerChangeBus.Listener listener = received::add;
        try {
            LedgerChangeBus.addListener(listener);
            LedgerChangeBus.removeListener(listener);

            LedgerChangeBus.publish(LedgerChangeEvent.SAVINGS_PLAN);

            assertTrue(received.isEmpty());
            assertEquals(LedgerChangeEvent.SAVINGS_PLAN, LedgerChangeBus.getLastEvent());
        } finally {
            LedgerChangeBus.removeListener(listener);
            LedgerChangeBus.setDispatcher(null);
        }
    }
}
