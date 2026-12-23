package com.keval.music.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PremiumTest {
    @Test fun offUntilTheWebsiteSwitchesItOn() {
        val r = AppReleases.parse("""{"versionCode":150,"versionName":"1.1.150"}""")!!
        assertFalse(r.premium.enabled)
        assertFalse(PremiumFeatures.locked(r.premium, PremiumFeatures.DOWNLOAD, premium = false))
        assertFalse(PremiumFeatures.locked(null, PremiumFeatures.DOWNLOAD, premium = false))
    }

    @Test fun onlyTheListedFeaturesNeedIt() {
        val r = AppReleases.parse("""{"versionCode":150,"versionName":"1.1.150","premium":{"enabled":true,"features":["download","room_create"],"price":"₹99 a month"}}""")!!
        assertTrue(PremiumFeatures.locked(r.premium, PremiumFeatures.DOWNLOAD, premium = false))
        assertTrue(PremiumFeatures.locked(r.premium, PremiumFeatures.ROOM_CREATE, premium = false))
        assertFalse(PremiumFeatures.locked(r.premium, PremiumFeatures.STATS, premium = false), "not listed: free")
        assertFalse(PremiumFeatures.locked(r.premium, PremiumFeatures.DOWNLOAD, premium = true), "has Premium")
        assertEquals("₹99 a month", r.premium.price)
    }

    @Test fun everythingWhenNoListIsGiven() {
        val r = AppReleases.parse("""{"versionCode":150,"versionName":"1.1.150","premium":{"enabled":true}}""")!!
        PremiumFeatures.ALL.forEach { assertTrue(PremiumFeatures.locked(r.premium, it, premium = false), it) }
    }

    @Test fun payLinkKnowsWhoIsPaying() {
        val plan = PremiumPlan(enabled = true, payUrl = "upi://pay?pa=vibe@bank&am=99&tn=Premium {uid}")
        assertEquals("upi://pay?pa=vibe@bank&am=99&tn=Premium abc123", PremiumFeatures.payLink(plan, "abc123", "a@b.c", "x"))
        assertEquals("https://site/premium", PremiumFeatures.payLink(PremiumPlan(), "abc", null, "https://site/premium"))
    }

    @Test fun lockedForSomePeopleOnly() {
        val maitrik = PremiumFeatures.personKey("uid-maitrik")
        val plan = PremiumPlan(enabled = false, lockedFor = listOf(maitrik))
        assertTrue(PremiumFeatures.locked(plan, PremiumFeatures.DOWNLOAD, premium = false, uid = "uid-maitrik"), "named: locked")
        assertFalse(PremiumFeatures.locked(plan, PremiumFeatures.DOWNLOAD, premium = false, uid = "uid-someone"), "everyone else: free")
        assertFalse(PremiumFeatures.locked(plan, PremiumFeatures.DOWNLOAD, premium = false, uid = null), "signed out: free")
        assertFalse(PremiumFeatures.locked(plan, PremiumFeatures.DOWNLOAD, premium = true, uid = "uid-maitrik"), "named, but paid")
        assertEquals(16, maitrik.length)
        assertEquals(maitrik, PremiumFeatures.personKey("uid-maitrik"), "the same every time")
        assertEquals("16a24cd10cb3bfd6", maitrik, "the same key tools/premium/grant.py works out")
    }

    @Test fun premiumStaysOnItsPhone() {
        val mine = PremiumFeatures.deviceKey("android-id-1")
        val other = PremiumFeatures.deviceKey("android-id-2")
        val grant = PremiumGrant(true, device = mine)
        assertTrue(grant.isOn(1000, mine), "the phone it was given on")
        assertFalse(grant.isOn(1000, other), "the same account on another phone")
        assertTrue(grant.onOtherPhone(1000, other))
        assertFalse(grant.onOtherPhone(1000, mine))
        assertTrue(PremiumGrant(true).isOn(1000, other), "not linked to a phone: any phone")
        assertEquals(16, mine.length)
        assertEquals("aff802f6101f31a3", PremiumFeatures.deviceKey("android-id-1"), "the same key the admin panels expect")
    }

    @Test fun grantsCanEnd() {
        assertTrue(PremiumGrant(true).isOn(1000))
        assertTrue(PremiumGrant(true, until = 2000).isOn(1000))
        assertFalse(PremiumGrant(true, until = 2000).isOn(3000))
        assertFalse(PremiumGrant(false).isOn(1000))
    }
}
