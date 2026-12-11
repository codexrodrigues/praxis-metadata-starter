package org.praxisplatform.uischema.openapi;

import org.junit.jupiter.api.Test;
import org.springdoc.core.models.GroupedOpenApi;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenApiDocumentWarmupTest {

    @Test
    void doesNotLoadGroupsWhenTheHostDidNotOptInAndMarksWarmedTrue() {
        OpenApiDocumentService documentService = mock(OpenApiDocumentService.class);
        OpenApiDocumentWarmup warmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("human-resources")),
                Runnable::run,
                false);

        warmup.warmAfterApplicationReady();

        verify(documentService, never()).getDocumentForGroup("human-resources");
        assertTrue(warmup.isWarmed());
        assertEquals(0, warmup.warmupCompletion().getNow(-1));
    }

    @Test
    void warmsEveryDistinctPublishedGroup() {
        OpenApiDocumentService documentService = mock(OpenApiDocumentService.class);
        OpenApiDocumentWarmup warmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("human-resources"), group("operations"), group("human-resources")),
                Runnable::run,
                true);

        warmup.warmAfterApplicationReady();

        verify(documentService).getDocumentForGroup("human-resources");
        verify(documentService).getDocumentForGroup("operations");
        assertTrue(warmup.isWarmed());
        assertEquals(2, warmup.warmupCompletion().getNow(-1));
    }

    @Test
    void continuesWhenOneGroupCannotBeWarmed() {
        OpenApiDocumentService documentService = mock(OpenApiDocumentService.class);
        when(documentService.getDocumentForGroup("operations")).thenThrow(new IllegalStateException("unavailable"));
        OpenApiDocumentWarmup warmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("operations"), group("human-resources")),
                Runnable::run,
                true);

        warmup.warmAfterApplicationReady();

        verify(documentService).getDocumentForGroup("operations");
        verify(documentService).getDocumentForGroup("human-resources");
        assertTrue(warmup.isWarmed());
        assertEquals(1, warmup.warmupCompletion().getNow(-1));
    }

    @Test
    void completesFutureExceptionallyOnRejectedExecutionAndFatalThrowable() {
        OpenApiDocumentService documentService = mock(OpenApiDocumentService.class);
        OpenApiDocumentWarmup rejectedWarmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("operations")),
                task -> {
                    throw new RejectedExecutionException("executor shut down");
                },
                true);

        rejectedWarmup.warmAfterApplicationReady();

        assertFalse(rejectedWarmup.isWarmed());
        assertTrue(rejectedWarmup.warmupCompletion().isCompletedExceptionally());
        ExecutionException rejectedEx = assertThrows(ExecutionException.class,
                () -> rejectedWarmup.warmupCompletion().get());
        assertInstanceOf(RejectedExecutionException.class, rejectedEx.getCause());

        when(documentService.getDocumentForGroup("operations")).thenThrow(new AssertionError("fatal"));
        OpenApiDocumentWarmup errorWarmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("operations")),
                Runnable::run,
                true);

        assertThrows(AssertionError.class, errorWarmup::warmAfterApplicationReady);
        assertTrue(errorWarmup.warmupCompletion().isCompletedExceptionally());
        ExecutionException errorEx = assertThrows(ExecutionException.class,
                () -> errorWarmup.warmupCompletion().get());
        assertInstanceOf(AssertionError.class, errorEx.getCause());
    }

    @Test
    void warmupCompletionReturnsDefensiveCopyThatCannotCorruptInternalFuture() {
        OpenApiDocumentService documentService = mock(OpenApiDocumentService.class);
        OpenApiDocumentWarmup warmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("human-resources")),
                Runnable::run,
                true);

        CompletableFuture<Integer> externalView = warmup.warmupCompletion();
        assertTrue(externalView.cancel(true));
        assertTrue(externalView.isCancelled());
        assertFalse(warmup.warmupCompletion().isDone());

        warmup.warmAfterApplicationReady();

        assertTrue(warmup.isWarmed());
        assertEquals(1, warmup.warmupCompletion().getNow(-1));
    }

    @Test
    void warmAfterApplicationReadySkipsDuplicateSchedulingAfterWarmAllNow() {
        OpenApiDocumentService documentService = mock(OpenApiDocumentService.class);
        var scheduledTasks = new java.util.concurrent.atomic.AtomicInteger();
        OpenApiDocumentWarmup warmup = new OpenApiDocumentWarmup(
                documentService,
                List.of(group("human-resources")),
                task -> {
                    scheduledTasks.incrementAndGet();
                    task.run();
                },
                true);

        assertEquals(1, warmup.warmAllNow());
        assertTrue(warmup.isWarmed());

        warmup.warmAfterApplicationReady();

        assertEquals(0, scheduledTasks.get());
        verify(documentService, org.mockito.Mockito.times(1)).getDocumentForGroup("human-resources");
    }

    private GroupedOpenApi group(String name) {
        return GroupedOpenApi.builder().group(name).pathsToMatch("/**").build();
    }
}
