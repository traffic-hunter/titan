package org.traffichunter.titan.core.test.implementation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.EventLoop;
import org.traffichunter.titan.core.channel.TaskEventLoop;
import org.traffichunter.titan.core.util.concurrent.Promise;
import org.traffichunter.titan.core.util.concurrent.ScheduledPromise;
import org.traffichunter.titan.core.util.management.instrument.Meters;

/**
 * @author yungwang-o
 */
class TaskEventLoopTest {

    private static long meter(String id) {
        return Meters.global().meters().stream()
                .filter(meter -> meter.id().equals(id))
                .findFirst()
                .orElseThrow()
                .value();
    }

    @Nested
    class TaskTest {

        private final EventLoop eventLoop = new TaskEventLoop();

        @BeforeEach
        void setUp() {
            eventLoop.start();
        }

        @AfterEach
        void tearDown() {
            eventLoop.gracefullyShutdown(5, TimeUnit.SECONDS);
        }

        @Test
        void taskRegisterTest() {
            AtomicInteger count = new AtomicInteger();

            RunnableTask runnableTask1 = new RunnableTask(count);
            eventLoop.execute(runnableTask1);

            RunnableTask runnableTask2 = new RunnableTask(count);
            eventLoop.execute(runnableTask2);

            RunnableTask runnableTask3 = new RunnableTask(count);
            eventLoop.execute(runnableTask3);

            Awaitility.await().atMost(5, TimeUnit.SECONDS)
                    .until(() -> runnableTask1.isDone && runnableTask2.isDone && runnableTask3.isDone);

            assertThat(runnableTask1.value).isEqualTo(1);
            assertThat(runnableTask2.value).isEqualTo(2);
            assertThat(runnableTask3.value).isEqualTo(3);
        }

        @Test
        void execute_task_through_jdk_executor_contract() throws InterruptedException {
            Executor executor = eventLoop;
            CountDownLatch executed = new CountDownLatch(1);

            executor.execute(() -> {
                assertThat(eventLoop.inEventLoop()).isTrue();
                executed.countDown();
            });

            assertThat(executed.await(3, TimeUnit.SECONDS)).isTrue();
        }

        @Test
        void submit_and_schedule_through_jdk_executor_service_contract() throws Exception {
            ScheduledExecutorService executor = eventLoop;
            CountDownLatch scheduledTask = new CountDownLatch(1);

            Future<String> submitted = executor.submit(() -> { }, "completed");
            ScheduledFuture<?> scheduled = executor.schedule(
                    scheduledTask::countDown,
                    10,
                    TimeUnit.MILLISECONDS
            );

            assertThat(submitted.get(3, TimeUnit.SECONDS)).isEqualTo("completed");
            assertThat(scheduled.get(3, TimeUnit.SECONDS)).isNull();
            assertThat(scheduledTask.getCount()).isZero();
        }

        @Test
        void invoke_tasks_from_outside_event_loop() throws Exception {
            List<Future<Integer>> results = eventLoop.invokeAll(List.of(
                    () -> 1,
                    () -> 2
            ));

            assertThat(results).hasSize(2);
            assertThat(results.get(0).get()).isEqualTo(1);
            assertThat(results.get(1).get()).isEqualTo(2);
            Integer first = eventLoop.invokeAny(List.of(() -> 3, () -> 4));
            assertThat(first).isIn(3, 4);
        }

        @Test
        void reject_bulk_invocation_from_event_loop() throws Exception {
            Promise<Void> result = eventLoop.submit(() -> {
                assertThatThrownBy(() -> eventLoop.invokeAll(List.of(() -> 1)))
                        .isInstanceOf(RejectedExecutionException.class);
            });

            result.get(3, TimeUnit.SECONDS);
        }

        @Test
        void time_spent_in_a_task_counts_as_busy_time() throws Exception {
            long before = meter("titan.eventloop.busy.time{type=task}");

            eventLoop.submit(() -> {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }).get(5, TimeUnit.SECONDS);

            Awaitility.await().atMost(5, TimeUnit.SECONDS)
                    .until(() -> meter("titan.eventloop.busy.time{type=task}") - before
                            >= TimeUnit.MILLISECONDS.toNanos(50));
        }

        @Test
        void taskCallablePromiseTest() throws Exception {
            AtomicInteger count = new AtomicInteger();

            CallableTask task1 = new CallableTask(count, 1);
            Promise<Integer> promise = eventLoop.submit(task1);

            Awaitility.await().atMost(5, TimeUnit.SECONDS)
                    .until(promise::isDone);

            assertThat(promise.get().intValue()).isEqualTo(1);
        }

        @Test
        void scheduledTaskTest() throws Exception {
            AtomicInteger counter = new AtomicInteger(0);
            Thread loopThread = eventLoop.submit(Thread::currentThread).get(5, TimeUnit.SECONDS);

            RunnableTask runnableTask1 = new RunnableTask(counter);
            eventLoop.schedule(runnableTask1, 500, TimeUnit.MILLISECONDS);

            RunnableTask runnableTask2 = new RunnableTask(counter);
            eventLoop.schedule(runnableTask2, 800, TimeUnit.MILLISECONDS);

            RunnableTask runnableTask3 = new RunnableTask(counter);
            eventLoop.schedule(runnableTask3, 200, TimeUnit.MILLISECONDS);

            Awaitility.await().atMost(150, TimeUnit.MILLISECONDS)
                    .pollDelay(0, TimeUnit.MILLISECONDS)
                    .pollInterval(5, TimeUnit.MILLISECONDS)
                    .until(() -> loopThread.getState() == Thread.State.TIMED_WAITING);
            assertThat(counter.get()).isZero();

            Awaitility.await().atMost(5, TimeUnit.SECONDS)
                    .until(() -> runnableTask1.isDone && runnableTask2.isDone && runnableTask3.isDone);

            assertThat(runnableTask1.value).isEqualTo(2);
            assertThat(runnableTask2.value).isEqualTo(3);
            assertThat(runnableTask3.value).isEqualTo(1);
        }

        @Test
        void scheduledTaskPromiseTest() {
            AtomicInteger counter = new AtomicInteger(0);

            CallableTask task1 = new CallableTask(counter, 1);
            Promise<Integer> promise1 = eventLoop.schedule(task1, 500, TimeUnit.MILLISECONDS);

            CallableTask task2 = new CallableTask(counter, 2);
            Promise<Integer> promise2 = eventLoop.schedule(task2, 100, TimeUnit.MILLISECONDS);

            CallableTask task3 = new CallableTask(counter, 3);
            Promise<Integer> promise3 = eventLoop.schedule(task3, 800, TimeUnit.MILLISECONDS);

            Awaitility.await().atMost(5, TimeUnit.SECONDS)
                    .until(() -> promise1.isDone() && promise2.isDone() && promise3.isDone());

            assertThat(task1.value).isEqualTo(1);
            assertThat(task2.value).isEqualTo(2);
            assertThat(task3.value).isEqualTo(3);
            assertThat(promise1.isSuccess()).isTrue();
            assertThat(promise2.isSuccess()).isTrue();
            assertThat(promise3.isSuccess()).isTrue();
            assertThat(task1.count).isEqualTo(2);
            assertThat(task2.count).isEqualTo(1);
            assertThat(task3.count).isEqualTo(3);
        }

        @Test
        void scheduledAtFixedRateTest() throws InterruptedException {
            CountDownLatch countDownLatch = new CountDownLatch(3);
            AtomicInteger counter = new AtomicInteger(0);

            ScheduledPromise<?> f = eventLoop.scheduleAtFixedRate(
                    () -> {
                        try {
                            Thread.sleep(50);
                        } catch (InterruptedException ignore) {
                        }

                        counter.incrementAndGet();
                        countDownLatch.countDown();
                    }, 0, 100, TimeUnit.MILLISECONDS);

            assertTrue(countDownLatch.await(500, TimeUnit.MILLISECONDS));
            f.cancel(true);
            assertTrue(f.isCancelled());
            assertThat(counter.get()).isEqualTo(3);
        }

        @Test
        void scheduledWithFixedDelayTest() throws InterruptedException {
            CountDownLatch countDownLatch = new CountDownLatch(3);
            AtomicInteger counter = new AtomicInteger(0);

            ScheduledPromise<?> f = eventLoop.scheduleWithFixedDelay(
                    () -> {
                        try {
                            Thread.sleep(50);
                        } catch (InterruptedException ignore) {
                        }

                        counter.incrementAndGet();
                        countDownLatch.countDown();
                    }, 0, 100, TimeUnit.MILLISECONDS);

            assertTrue(countDownLatch.await(500, TimeUnit.MILLISECONDS));
            f.cancel(true);
            assertTrue(f.isCancelled());
            assertThat(counter.get()).isEqualTo(3);
        }
    }

    @Nested
    class ShutdownTest {

        private final EventLoop eventLoop = new TaskEventLoop();

        @Test
        void isStartTest() throws Exception {
            try {
                eventLoop.start();

                assertThat(eventLoop.isStarted()).isTrue();

                Thread loopThread = eventLoop.submit(Thread::currentThread).get(5, TimeUnit.SECONDS);
                Awaitility.await().atMost(5, TimeUnit.SECONDS)
                        .until(() -> loopThread.getState() == Thread.State.WAITING);
            } finally {
                eventLoop.gracefullyShutdown(0, TimeUnit.MILLISECONDS);
            }
        }

        @Test
        void isShutdownTest() throws Exception {
            try {
                eventLoop.start();
            } finally {
                eventLoop.gracefullyShutdown(200, TimeUnit.MILLISECONDS);
            }

            Thread.sleep(300);

            assertThat(eventLoop.isStarted()).isFalse();
            assertThat(eventLoop.isShutdown()).isTrue();
        }

        @Test
        void shutdownWithoutQueuedTasksDoesNotWaitForTimeoutTest() {
            eventLoop.start();

            long startedAt = System.nanoTime();
            eventLoop.gracefullyShutdown(1, TimeUnit.SECONDS);

            Awaitility.await()
                    .atMost(500, TimeUnit.MILLISECONDS)
                    .untilAsserted(() -> assertTrue(eventLoop.isShutdown()));
            assertThat(System.nanoTime() - startedAt).isLessThan(TimeUnit.SECONDS.toNanos(1));
        }

        @Test
        void loop_is_metered_from_start_until_shutdown() {
            CountDownLatch releaseTask = new CountDownLatch(1);

            eventLoop.start();
            try {
                eventLoop.execute(() -> {
                    try {
                        releaseTask.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                for (int i = 0; i < 3; i++) {
                    eventLoop.execute(() -> { });
                }

                // Other loops in this JVM may still be stopping, so the values are compared, not matched.
                Awaitility.await().atMost(5, TimeUnit.SECONDS)
                        .until(() -> meter("titan.eventloop.pending.tasks.max{type=task}") >= 3);
                long running = meter("titan.eventloop.count{type=task}");
                assertThat(running).isPositive();

                releaseTask.countDown();
                eventLoop.gracefullyShutdown(5, TimeUnit.SECONDS);
                Awaitility.await().atMost(5, TimeUnit.SECONDS).until(eventLoop::isTerminated);

                assertThat(meter("titan.eventloop.count{type=task}")).isLessThan(running);
            } finally {
                releaseTask.countDown();
                eventLoop.shutdownNow();
            }
        }

        @Test
        void shutdownBeforeStartTerminatesEventLoopTest() throws Exception {
            eventLoop.shutdown();

            assertThat(eventLoop.awaitTermination(1, TimeUnit.SECONDS)).isTrue();
            assertThat(eventLoop.isTerminated()).isTrue();
        }

        @Test
        void rejectNewTasksAfterShutdownBeginsTest() throws Exception {
            CountDownLatch taskStarted = new CountDownLatch(1);
            CountDownLatch releaseTask = new CountDownLatch(1);

            eventLoop.start();
            try {
                eventLoop.execute(() -> {
                    taskStarted.countDown();
                    try {
                        releaseTask.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                assertTrue(taskStarted.await(5, TimeUnit.SECONDS));
                eventLoop.shutdown();

                assertThatThrownBy(() -> eventLoop.execute(() -> { }))
                        .isInstanceOf(RejectedExecutionException.class);
                releaseTask.countDown();
                Awaitility.await().atMost(5, TimeUnit.SECONDS).until(eventLoop::isTerminated);
            } finally {
                releaseTask.countDown();
                eventLoop.shutdownNow();
            }
        }

        @Test
        void shutdownNowReturnsTasksThatNeverStartedTest() throws Exception {
            CountDownLatch taskStarted = new CountDownLatch(1);
            CountDownLatch releaseTask = new CountDownLatch(1);
            Runnable pendingTask = () -> { };

            eventLoop.start();
            try {
                eventLoop.execute(() -> {
                    taskStarted.countDown();
                    try {
                        releaseTask.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                assertTrue(taskStarted.await(5, TimeUnit.SECONDS));

                eventLoop.execute(pendingTask);
                List<Runnable> pendingTasks = eventLoop.shutdownNow();

                assertThat(pendingTasks).contains(pendingTask);
                assertThatThrownBy(() -> eventLoop.execute(() -> { }))
                        .isInstanceOf(RejectedExecutionException.class);
            } finally {
                releaseTask.countDown();
                eventLoop.shutdownNow();
                Awaitility.await().atMost(5, TimeUnit.SECONDS).until(eventLoop::isTerminated);
            }
        }

        @Test
        void cancelQueuedTaskAfterGracefulShutdownTimeoutTest() throws Exception {
            CountDownLatch taskStarted = new CountDownLatch(1);
            CountDownLatch releaseTask = new CountDownLatch(1);
            AtomicInteger executions = new AtomicInteger();

            eventLoop.start();
            try {
                eventLoop.execute(() -> {
                    taskStarted.countDown();
                    try {
                        releaseTask.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                assertTrue(taskStarted.await(5, TimeUnit.SECONDS));

                Promise<Integer> queuedTask = eventLoop.submit(executions::incrementAndGet);
                eventLoop.gracefullyShutdown(100, TimeUnit.MILLISECONDS);
                Thread.sleep(150);
                releaseTask.countDown();

                Awaitility.await()
                        .atMost(5, TimeUnit.SECONDS)
                        .until(eventLoop::isTerminated);
                assertThat(queuedTask.isCancelled()).isTrue();
                assertThat(executions.get()).isZero();
            } finally {
                releaseTask.countDown();
                eventLoop.shutdownNow();
            }
        }

        @Test
        void completeQueuedTasksBeforeShutdownTest() {
            eventLoop.start();

            DelayRunnableTask task1 = new DelayRunnableTask(100);
            eventLoop.execute(task1);

            DelayRunnableTask task2 = new DelayRunnableTask(200);
            eventLoop.execute(task2);

            eventLoop.gracefullyShutdown(300, TimeUnit.MILLISECONDS);

            Awaitility.await()
                    .atMost(500, TimeUnit.MILLISECONDS)
                    .untilAsserted(() -> {
                        assertTrue(task1.isDone);
                        assertTrue(task2.isDone);
                        assertTrue(eventLoop.isShutdown());
                    });
        }

        @Test
        void cancelScheduledTasksDuringGracefulShutdownTest() {
            eventLoop.start();

            AtomicInteger counter = new AtomicInteger(0);
            RunnableTask task1 = new RunnableTask(counter);
            ScheduledPromise<?> scheduleTask1 = eventLoop.schedule(task1, 100, TimeUnit.MILLISECONDS);

            RunnableTask task2 = new RunnableTask(counter);
            ScheduledPromise<?> scheduleTask2 = eventLoop.schedule(task2, 300, TimeUnit.MILLISECONDS);

            eventLoop.gracefullyShutdown(200, TimeUnit.MILLISECONDS);

            Awaitility.await()
                    .atMost(5, TimeUnit.SECONDS)
                    .untilAsserted(() -> {
                        assertTrue(scheduleTask1.isCancelled());
                        assertTrue(scheduleTask2.isCancelled());
                        assertThat(counter.get()).isZero();
                        assertTrue(eventLoop.isShutdown());
                    });
        }
    }

    private static class DelayRunnableTask implements Runnable {

        final long delay;
        boolean isDone = false;

        public DelayRunnableTask(final long delay) {
            this.delay = delay;
        }

        @Override
        public void run() {
            try {
                Thread.sleep(delay);
                isDone = true;
            } catch (InterruptedException ignored) {}
        }
    }

    private static class RunnableTask implements Runnable {
        final AtomicInteger counter;
        int value;
        boolean isDone = false;

        public RunnableTask(final AtomicInteger counter) {
            this.counter = counter;
        }

        @Override
        public void run() {
            value = counter.incrementAndGet();
            isDone = true;
        }
    }

    private static class CallableTask implements Callable<Integer> {
        final AtomicInteger counter;
        int count;
        final int value;

        public CallableTask(final AtomicInteger counter, final int value) {
            this.counter = counter;
            this.value = value;
        }

        @Override
        public Integer call() {
            count = counter.incrementAndGet();
            return value;
        }
    }
}
