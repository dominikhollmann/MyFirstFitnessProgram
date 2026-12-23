package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    private fun release() = JSONObject("""{"tag_name":"v0.2.14","assets":[
        {"name":"Training.apk","size":456,"digest":"sha256:${"f".repeat(64)}"}
    ]}""")

    @Test fun onlyNewStableVersions() {
        assertEquals(14L, releaseUpdate(release(), 13)?.code)
        assertNull(releaseUpdate(release(), 14))
        assertNull(releaseUpdate(release(), 15))
        for (flag in listOf("draft","prerelease")) assertNull(releaseUpdate(release().put(flag,true), 1))
        assertNull(releaseUpdate(release().put("tag_name","v0.2.15/other"),1))
    }

    @Test fun requireExpectedArtifactAndDigest() {
        for ((key,value) in mapOf("name" to "other.apk", "digest" to "invalid", "size" to 0)) {
            val json = release()
            json.items("assets").single().put(key,value)
            assertNull(releaseUpdate(json, 1))
        }
    }
}
