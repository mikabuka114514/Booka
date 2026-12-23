package com.example.budgetapp.util.autotrack;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AutoTrackConfirmQueueTest {

    private static AutoTrackConfirmItem item(double amount) {
        AutoTrackConfirmItem item = new AutoTrackConfirmItem();
        item.amount = amount;
        return item;
    }

    @Test
    public void itemsAreReturnedInFifoOrder() {
        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(3);
        AutoTrackConfirmItem first = item(1.00d);
        AutoTrackConfirmItem second = item(2.00d);

        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue("first", first));
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue("second", second));

        AutoTrackConfirmQueue.Entry polledFirst = queue.poll();
        AutoTrackConfirmQueue.Entry polledSecond = queue.poll();

        assertNotNull(polledFirst);
        assertNotNull(polledSecond);
        assertEquals("first", polledFirst.key);
        assertEquals(1.00d, polledFirst.item.amount, 0.0001d);
        assertEquals("second", polledSecond.key);
        assertEquals(2.00d, polledSecond.item.amount, 0.0001d);
        assertNull(queue.poll());
        assertTrue(queue.isEmpty());
    }

    @Test
    public void duplicateKeyDoesNotReplaceOriginalItem() {
        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(2);
        AutoTrackConfirmItem original = item(5.00d);

        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue("same", original));
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.DUPLICATE,
                queue.enqueue("same", item(99.00d)));

        assertEquals(1, queue.size());
        assertEquals(5.00d, queue.poll().item.amount, 0.0001d);
    }

    @Test
    public void queueRejectsOverflowInsteadOfSilentlyDroppingAnExistingItem() {
        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(1);
        AutoTrackConfirmItem first = item(3.00d);

        assertEquals(AutoTrackConfirmQueue.EnqueueResult.ENQUEUED,
                queue.enqueue("first", first));
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.FULL,
                queue.enqueue("second", item(4.00d)));

        assertEquals(1, queue.size());
        assertTrue(queue.contains("first"));
        assertFalse(queue.contains("second"));
        assertEquals(first, queue.poll().item);
    }

    @Test
    public void invalidItemsAndKeysAreRejected() {
        AutoTrackConfirmQueue queue = new AutoTrackConfirmQueue(2);

        assertEquals(AutoTrackConfirmQueue.EnqueueResult.INVALID,
                queue.enqueue(" ", item(1.00d)));
        assertEquals(AutoTrackConfirmQueue.EnqueueResult.INVALID,
                queue.enqueue("valid", null));
        assertEquals(0, queue.size());
    }
}
