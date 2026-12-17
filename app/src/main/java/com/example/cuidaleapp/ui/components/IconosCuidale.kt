package com.example.cuidaleapp.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Íconos propios de la app que no existen en Material. Se tiñen como cualquier Icon(). */
object IconosCuidale {

    /** Libro con una "i" de información: términos y condiciones. */
    val Terminos: ImageVector by lazy {
        ImageVector.Builder(
            name = "Terminos",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                // Tapa
                moveTo(6f, 2f)
                horizontalLineTo(18f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
                verticalLineTo(20f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(6f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
                verticalLineTo(4f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
                close()
                // Lomo
                moveTo(7f, 3.5f)
                horizontalLineTo(7.8f)
                verticalLineTo(16.6f)
                horizontalLineTo(7f)
                close()
                // Canto de las hojas
                moveTo(7f, 17.4f)
                horizontalLineTo(18.5f)
                verticalLineTo(19.2f)
                horizontalLineTo(7.4f)
                arcToRelative(0.9f, 0.9f, 0f, false, true, -0.4f, -0.9f)
                close()
                // Punto de la i
                moveTo(13.5f, 5.6f)
                arcToRelative(1.35f, 1.35f, 0f, true, true, 0f, 2.7f)
                arcToRelative(1.35f, 1.35f, 0f, true, true, 0f, -2.7f)
                close()
                // Trazo de la i
                moveTo(12.4f, 9.6f)
                horizontalLineTo(14.6f)
                verticalLineTo(15.2f)
                horizontalLineTo(12.4f)
                close()
            }
        }.build()
    }
}
