package com.ahmedbadr.myai.gemini

import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiChatRepositoryDispatcherTest {
    @Test
    fun generationFlowRunsUpstreamOnIoAndKeepsCollectorOnItsOriginalContext() = runBlocking {
        val collectorThread = Thread.currentThread()
        var upstreamThread: Thread? = null

        flow {
            upstreamThread = Thread.currentThread()
            emit("chunk")
        }.flowOnGenerationIo().collect {
            assertSame(collectorThread, Thread.currentThread())
            assertTrue(it == "chunk")
        }

        assertNotSame(collectorThread, upstreamThread)
    }
}
