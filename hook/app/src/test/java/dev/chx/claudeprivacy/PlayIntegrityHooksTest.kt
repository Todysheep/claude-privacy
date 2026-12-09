package dev.chx.claudeprivacy

import org.junit.Assert.*
import org.junit.Test

class PlayIntegrityHooksTest {
    class Task {
        val errors = mutableListOf<Exception>()
        fun reject(error: Exception) { errors.add(error) }
    }

    abstract class AbstractTask {
        abstract val error: Exception?
    }

    class ConcreteTask : AbstractTask() {
        override var error: Exception? = null
    }

    // Play services exposes Task through TaskCompletionSource, not a constructible Task return type.
    class CompletionSource {
        private val task = ConcreteTask()
        fun result(): AbstractTask = task
        fun reject(error: Exception) { task.error = error }
    }

    @Test fun requestSuppressionReturnsACompletedFailure() {
        val task = failedIntegrityTask(Task::class.java, Task::class.java, null)() as Task
        assertEquals(1, task.errors.size)
        assertTrue(task.errors.single() is SecurityException)
    }

    @Test fun abstractTaskReturnsACompletedFailureThroughItsSource() {
        val failed = failedIntegrityTask(AbstractTask::class.java, CompletionSource::class.java, "result")
        val first = failed() as AbstractTask
        val second = failed() as AbstractTask
        assertTrue(first.error is SecurityException)
        assertTrue(second.error is SecurityException)
        assertNotSame(first, second)
    }

    @Test fun warmupPrimitiveParametersResolveToTheirJvmTypes() {
        val loader = checkNotNull(javaClass.classLoader)
        assertEquals(java.lang.Long.TYPE, integrityParameterType("J", loader))
        assertEquals(Integer.TYPE, integrityParameterType("I", loader))
    }
}
