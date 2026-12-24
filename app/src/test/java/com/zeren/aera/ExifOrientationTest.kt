package com.zeren.aera

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExifOrientationTest {
    @Test
    fun mapsAllExifOrientationValuesToRotationAndMirror() {
        assertNull(exifTransform(ExifInterface.ORIENTATION_UNDEFINED))
        assertNull(exifTransform(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(ExifTransform(0, true), exifTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        assertEquals(ExifTransform(180, false), exifTransform(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(ExifTransform(180, true), exifTransform(ExifInterface.ORIENTATION_FLIP_VERTICAL))
        assertEquals(ExifTransform(90, true), exifTransform(ExifInterface.ORIENTATION_TRANSPOSE))
        assertEquals(ExifTransform(90, false), exifTransform(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(ExifTransform(270, true), exifTransform(ExifInterface.ORIENTATION_TRANSVERSE))
        assertEquals(ExifTransform(270, false), exifTransform(ExifInterface.ORIENTATION_ROTATE_270))
    }
}
