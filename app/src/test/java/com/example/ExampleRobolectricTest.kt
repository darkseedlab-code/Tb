package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.util.CommandLogger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Termux Browser", appName)
    }

    @Test
    fun `commandLogger exports valid json in Android runtime`() {
        CommandLogger.clear()
        CommandLogger.record(
            method = "POST",
            endpoint = "/open",
            payload = "{\"url\":\"https://google.com\"}",
            statusCode = 200,
            responseSummary = "Loaded in background",
            durationMs = 50,
            isSuccess = true,
            clientIp = "127.0.0.1"
        )

        val json = CommandLogger.exportLogsAsJson()
        val parsed = org.json.JSONObject(json)
        assertEquals("ok", parsed.getString("status"))
        assertEquals(1, parsed.getInt("total"))
        val array = parsed.getJSONArray("logs")
        assertEquals(1, array.length())
        val item = array.getJSONObject(0)
        assertEquals("/open", item.getString("endpoint"))
        assertEquals("127.0.0.1", item.getString("clientIp"))
    }

    @Test
    fun `cookieManager sets and gets cookies in runtime`() {
        val cm = android.webkit.CookieManager.getInstance()
        cm.setAcceptCookie(true)
        val testUrl = "https://example.com"
        cm.setCookie(testUrl, "auth_token=super_secret_123; Path=/")
        cm.flush()
        val cookies = cm.getCookie(testUrl)
        assertTrue(cookies.contains("auth_token=super_secret_123"))
    }
}
