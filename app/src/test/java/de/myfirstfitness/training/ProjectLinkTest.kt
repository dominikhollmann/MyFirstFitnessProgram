package de.myfirstfitness.training

import org.junit.Assert.*
import org.junit.Test

class ProjectLinkTest {
    private val url="https://chatgpt.com/g/g-p-123abc-my-trainer/project"

    @Test fun keepsOnlyTheProjectAddress() {
        assertEquals(url,projectLink("  $url/?source=app#part "))
        assertEquals(url,projectLink(url))
    }

    @Test fun refusesChatsInvitesAndUntrustedHosts() {
        listOf("", "https://chatgpt.com/", "https://chatgpt.com/share/abc",
            url.replace("/project","/c/abc"),url.replace("g-p-","g-"),
            url.replace("https:","http:"),url.replace(".com",".com.example"),
            url.replace(".com",".com@evil.example"),url.replace(".com",".com:1234"),
            url.replace("123abc","123%2Fabc")).forEach { assertNull(it,projectLink(it)) }
    }
}
