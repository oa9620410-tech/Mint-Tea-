package com.anterago.minttea.ai

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** نداء حقيقي واحد لـRouterPlus، يعمل فقط عند ضبط ROUTERPLUS_API_KEY. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RouterPlusLiveTest {
    @Test fun liveCallAnswersFromRouterPlus() {
        val key = System.getenv(RouterPlusClient.ENV_KEY).orEmpty()
        assumeTrue("ROUTERPLUS_API_KEY is not set", key.isNotBlank())
        val reply = runBlocking { RouterPlusClient().chat("Reply with OK", maxTokens = 16) }
        assertTrue(reply.text.isNotBlank())
        assertNotNull(reply.requestId)
    }
}
