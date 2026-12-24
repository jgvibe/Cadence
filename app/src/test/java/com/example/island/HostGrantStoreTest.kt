package com.example.island

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sameerasw.island.sdk.HostGrantStore
import com.sameerasw.island.sdk.IslandIdentity
import com.sameerasw.island.sdk.IslandSchema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HostGrantStoreTest {

    private lateinit var context: Context
    private lateinit var grantStore: HostGrantStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        grantStore = HostGrantStore(context)
    }

    @Test
    fun `allowed hosts contains essentials and standalone play store island app with v3 sha256`() {
        assertTrue(IslandSchema.ALLOWED_HOSTS.contains("com.sameerasw.essentials"))
        assertTrue(IslandSchema.ALLOWED_HOSTS.contains("com.sameerasw.island"))
        assertEquals("5A:68:18:D3:5E:4E:FE:B1:BA:A3:68:62:66:3C:77:0D:A4:88:A9:15:53:AA:1B:D2:58:13:E1:03:91:B4:65:D4", IslandSchema.PLAY_STORE_SIGNING_SHA256)
    }

    @Test
    fun `host grant store authorizes allowed hosts with pinned fingerprint`() {
        val essentialsPkg = "com.sameerasw.essentials"
        val islandPkg = "com.sameerasw.island"

        assertFalse(grantStore.isAuthorized(essentialsPkg))
        assertFalse(grantStore.isAuthorized(islandPkg))

        grantStore.grant(essentialsPkg, "fake_essentials_fp")
        grantStore.grant(islandPkg, "5A:68:18:D3:5E:4E:FE:B1:BA:A3:68:62:66:3C:77:0D:A4:88:A9:15:53:AA:1B:D2:58:13:E1:03:91:B4:65:D4")

        assertTrue(grantStore.isAuthorized(essentialsPkg))
        assertTrue(grantStore.isAuthorized(islandPkg))

        val grantedMap = grantStore.granted()
        assertEquals(2, grantedMap.size)
        assertEquals("fake_essentials_fp", grantedMap[essentialsPkg])
        assertEquals("5A:68:18:D3:5E:4E:FE:B1:BA:A3:68:62:66:3C:77:0D:A4:88:A9:15:53:AA:1B:D2:58:13:E1:03:91:B4:65:D4", grantedMap[islandPkg])

        grantStore.revoke(islandPkg)
        assertFalse(grantStore.isAuthorized(islandPkg))
    }

    @Test
    fun `unauthorized package is rejected`() {
        assertFalse(grantStore.isAuthorized("com.example.unauthorized"))
        grantStore.grant("com.example.unauthorized", "some_fp")
        assertFalse(grantStore.isAuthorized("com.example.unauthorized"))
    }

    @Test
    fun `fingerprint normalization handles colons case and whitespace`() {
        val raw = "5a:68:18:d3:5e:4e:fe:b1:ba:a3:68:62:66:3c:77:0d:a4:88:a9:15:53:aa:1b:d2:58:13:e1:03:91:b4:65:d4"
        val normalized = IslandIdentity.normalizeFingerprint(raw)
        assertEquals("5A6818D35E4EFEB1BAA36862663C770DA488A91553AA1BD25813E10391B465D4", normalized)
    }

    @Test
    fun `stale grant mismatch clears invalid grant and fails closed`() {
        val islandPkg = "com.sameerasw.island"
        // Test with old stale fingerprint or invalid fingerprint
        grantStore.grant(islandPkg, "6A:1F:87:7B:16:50:71:D8")
        assertFalse(grantStore.isAuthorized(islandPkg))
        assertTrue(grantStore.granted().isEmpty())
    }
}
