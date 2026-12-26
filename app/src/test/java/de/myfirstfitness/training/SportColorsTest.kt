package de.myfirstfitness.training

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class SportColorsTest {
    @Test fun distinctSportsAndReadableTextOnBothThemes() {
        for(palette in listOf(lightPalette,darkPalette)) {
            val sports=listOf("Schwimmen","Radfahren","Laufen","Krafttraining","Bouldern")
            val colors=sports.map { palette.sport(it) } + palette.accent
            assertEquals(6,colors.distinct().size)
            assertEquals(palette.accent,palette.sport("Wandern"))
            assertEquals(palette.accent,palette.sport("Sonstiges"))
            for(color in colors) {
                val text=color.luminance()
                val card=palette.surface.luminance()
                assertTrue((maxOf(text,card)+0.05f)/(minOf(text,card)+0.05f)>=4.5f)
            }
        }
    }
}
