package app.unstream.android.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Live provider harness. Skipped unless UNSTREAM_NETWORK_TEST=1, so the
 * normal unit suite stays offline and deterministic. Run with:
 * UNSTREAM_NETWORK_TEST=1 ./gradlew :app:testReleaseUnitTest
 *   --tests "*ProviderNetworkTest*"
 */
class ProviderNetworkTest {

    @Test
    fun deezerAndItunesSearchLive() = runBlocking {
        assumeTrue(System.getenv("UNSTREAM_NETWORK_TEST") == "1")
        // Dev machines behind an egress proxy: honor https_proxy so the
        // harness tests provider code, not local DNS.
        System.getenv("https_proxy")?.let { proxy ->
            val uri = java.net.URI(proxy)
            System.setProperty("java.net.useSystemProxies", "true")
            System.setProperty("https.proxyHost", uri.host ?: "")
            System.setProperty("https.proxyPort", uri.port.toString())
            System.setProperty("http.proxyHost", uri.host ?: "")
            System.setProperty("http.proxyPort", uri.port.toString())
            uri.userInfo?.split(":", limit = 2)?.let { parts ->
                java.net.Authenticator.setDefault(object : java.net.Authenticator() {
                    override fun getPasswordAuthentication() =
                        java.net.PasswordAuthentication(parts[0], parts.getOrNull(1)?.toCharArray())
                })
            }
        }
        val proxy = System.getenv("https_proxy")?.let { raw ->
            val uri = java.net.URI(raw)
            java.net.Proxy(
                java.net.Proxy.Type.HTTP,
                java.net.InetSocketAddress(uri.host, uri.port),
            )
        }
        val http = HttpClient(proxy)
        val deezer = DeezerProvider(http).search("poppy")
        println("Deezer items: ${deezer.size}, first: ${deezer.firstOrNull()?.name}")
        assertTrue("Deezer returned nothing", deezer.isNotEmpty())
        val itunes = ItunesProvider(http).search("poppy")
        println("iTunes items: ${itunes.size}, first: ${itunes.firstOrNull()?.name}")
        assertTrue("iTunes returned nothing", itunes.isNotEmpty())
        val probes = ConnectionDiagnostics(http).run()
        probes.forEach { println("${it.label} ok=${it.ok} ${it.ms}ms ${it.detail}") }
        assertTrue(probes.any { it.ok })
    }
}
