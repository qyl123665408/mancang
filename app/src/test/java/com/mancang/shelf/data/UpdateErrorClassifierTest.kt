package com.mancang.shelf.data

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** 2.1 检查更新失败分类单测：限流 / 超时 / 离线 / 服务异常 / 解析失败 / 其它。 */
class UpdateErrorClassifierTest {

    @Test
    fun httpStatusMapping() {
        assertEquals(UpdateErrorKind.RATE_LIMIT, UpdateErrorClassifier.classify(HttpStatusException(403)).kind)
        assertEquals(UpdateErrorKind.RATE_LIMIT, UpdateErrorClassifier.classify(HttpStatusException(429)).kind)
        assertEquals(UpdateErrorKind.SERVICE, UpdateErrorClassifier.classify(HttpStatusException(500)).kind)
        assertEquals(UpdateErrorKind.SERVICE, UpdateErrorClassifier.classify(HttpStatusException(502)).kind)
        assertEquals(UpdateErrorKind.SERVICE, UpdateErrorClassifier.classify(HttpStatusException(404)).kind)
    }

    @Test
    fun networkAndParseMapping() {
        assertEquals(UpdateErrorKind.TIMEOUT, UpdateErrorClassifier.classify(SocketTimeoutException("slow")).kind)
        assertEquals(UpdateErrorKind.OFFLINE, UpdateErrorClassifier.classify(UnknownHostException("api.github.com")).kind)
        assertEquals(UpdateErrorKind.OFFLINE, UpdateErrorClassifier.classify(ConnectException("refused")).kind)
        assertEquals(UpdateErrorKind.OFFLINE, UpdateErrorClassifier.classify(IOException("reset")).kind)
        assertEquals(UpdateErrorKind.PARSE, UpdateErrorClassifier.classify(SerializationException("bad json")).kind)
        assertEquals(UpdateErrorKind.PARSE, UpdateErrorClassifier.classify(IllegalArgumentException("bad")).kind)
        assertEquals(UpdateErrorKind.OTHER, UpdateErrorClassifier.classify(RuntimeException("boom")).kind)
    }
}