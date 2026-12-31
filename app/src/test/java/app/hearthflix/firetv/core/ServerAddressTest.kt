package app.hearthflix.firetv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    private fun check(input: String, expected: String?) = assertEquals(input, expected, ServerAddress.normalise(input))

    @Test fun keepsFullAddress() = check("http://192.168.1.10:8096", "http://192.168.1.10:8096")

    @Test fun trimsSpacesAndSlash() = check("  http://192.168.1.10:8096/ ", "http://192.168.1.10:8096")

    @Test fun addsSchemeAndJellyfinPort() = check("192.168.1.10", "http://192.168.1.10:8096")

    @Test fun keepsTypedPort() = check("jellyfin.local:9000", "http://jellyfin.local:9000")

    @Test fun keepsHttpsDefaultPort() = check("https://media.example.com", "https://media.example.com")

    @Test fun keepsBasePath() = check("https://example.com/jellyfin/", "https://example.com/jellyfin")

    @Test fun dropsWebClientPath() = check("http://nas:8096/web/index.html#/home", "http://nas:8096")

    @Test fun dropsWebClientPathAfterBasePath() = check("https://example.com/jf/web/", "https://example.com/jf")

    @Test fun dropsCredentials() = check("http://user:pass@nas:8096", "http://nas:8096")

    @Test fun rejectsUnusableText() {
        assertNull(ServerAddress.normalise(""))
        assertNull(ServerAddress.normalise("my server"))
        assertNull(ServerAddress.normalise("ftp://nas"))
    }
}
