package de.myfirstfitness.training

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ExerciseLinksTest {
    private val today=LocalDate.parse("2027-01-05")
    private val empty:Data=emptyMap()
    private val video="https://www.youtube.com/watch?v=example&t=45"
    private val example=java.io.File("../chatgpt-project/beispiele.json").readText()

    @Test fun libraryIsUniqueAndExistingIdsRemainStable() {
        val catalog=empty.library()
        assertEquals(62,catalog.size)
        assertEquals(catalog.size,catalog.distinctBy { it.str("name").lowercase() }.size)
        val links=catalog.filter { it.has("link") }
        assertEquals(59,links.distinctBy { it.str("link") }.size)
        links.forEach {
            assertEquals("www.zeit.de",linkHost(it.str("link")))
            assertTrue(it.str("description").isNotBlank())
            assertEquals(it.str("link"),it.definition().str("link"))
        }
        val custom=additionalExercises().first().put("exercise","my-version")
        val merged=mapOf("exercise:my-version" to custom).library()
        assertEquals(1,merged.count { it.str("name")==custom.str("name") })
        assertEquals("my-version",merged.first { it.str("name")==custom.str("name") }.str("exercise"))
    }

    @Test fun sessionDefinitionAndStepLinksRoundTrip() {
        val doc=JSONObject(example)
        doc.getJSONObject("uebungen").items("neu").first().put("link",video)
        val session=doc.items("neu").first().put("link","https://example.org/plan")
        val step=session.items("bloecke")[1].items("abschnitte").first().items("abschnitte").first()
        step.put("link","https://youtu.be/example")
        val parsed=empty.parseChange(doc.toString(),today)
        val data=parsed.library.associateBy { "exercise:"+it.str("exercise") }
        val original=parsed.plan.items("sessions").first()
        val resolved=data.resolveSession(original)
        assertEquals(video,resolved.steps().last().str("link"))
        assertFalse(original.steps().last().has("link"))
        val exported=original.driveSession()
        assertEquals("https://example.org/plan",exported.str("link"))
        assertEquals("https://youtu.be/example",exported.items("bloecke")[1].items("abschnitte").first().str("link"))
    }

    @Test fun unsafeOrMalformedUrlsAreRejected() {
        for(link in listOf("javascript:alert(1)","https://x.de@other.de/","http://example.org",
            "https://example.org:443","https://example.org/ bad","https://example.org/%xx","file:///tmp/x")) {
            assertNull(linkHost(link))
            val doc=JSONObject(example)
            doc.items("neu").first().put("link",link)
            assertThrows(IllegalArgumentException::class.java) { empty.parseChange(doc.toString(),today) }
        }
    }
}
