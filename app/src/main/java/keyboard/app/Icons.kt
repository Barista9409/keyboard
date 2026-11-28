package keyboard.app

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** 文字では表しにくいキーのアイコンを線で描く。 */
object Icons {
    /** ⌫ */
    fun backspace(canvas: Canvas, r: RectF, size: Float, paint: Paint) {
        val cx = r.centerX()
        val cy = r.centerY()
        val w = size * 1.3f
        val h = size * 0.85f
        val left = cx - w / 2
        val right = cx + w / 2
        val top = cy - h / 2
        val bottom = cy + h / 2
        val tip = left + h * 0.45f
        val p = Path().apply {
            moveTo(left, cy)
            lineTo(tip, top)
            lineTo(right, top)
            lineTo(right, bottom)
            lineTo(tip, bottom)
            close()
        }
        canvas.drawPath(p, paint)
        val xc = (tip + right) / 2 + h * 0.05f
        val d = h * 0.2f
        canvas.drawLine(xc - d, cy - d, xc + d, cy + d, paint)
        canvas.drawLine(xc - d, cy + d, xc + d, cy - d, paint)
    }

    /** ⏎ */
    fun enter(canvas: Canvas, r: RectF, size: Float, paint: Paint) {
        val cx = r.centerX()
        val cy = r.centerY()
        val w = size * 1.2f
        val h = size * 0.6f
        val right = cx + w / 2
        val left = cx - w / 2
        val top = cy - h / 2
        val bottom = cy + h / 2
        val p = Path().apply {
            moveTo(right, top)
            lineTo(right, bottom)
            lineTo(left, bottom)
        }
        canvas.drawPath(p, paint)
        val a = h * 0.5f
        canvas.drawLine(left, bottom, left + a, bottom - a, paint)
        canvas.drawLine(left, bottom, left + a, bottom + a, paint)
    }

    /** 空白 */
    fun space(canvas: Canvas, r: RectF, size: Float, paint: Paint) {
        val cx = r.centerX()
        val cy = r.centerY() + size * 0.15f
        val w = size * 1.2f
        val h = size * 0.25f
        val p = Path().apply {
            moveTo(cx - w / 2, cy - h)
            lineTo(cx - w / 2, cy)
            lineTo(cx + w / 2, cy)
            lineTo(cx + w / 2, cy - h)
        }
        canvas.drawPath(p, paint)
    }

    /** ↩（前のキーボードに戻る） */
    fun back(canvas: Canvas, r: RectF, size: Float, paint: Paint) {
        val cx = r.centerX()
        val cy = r.centerY()
        val w = size * 1.3f
        val h = size * 0.9f
        val top = cy - h / 2
        val bottom = cy + h / 2
        val left = cx - w / 2
        val rad = h / 2
        val turnX = cx + w / 2 - rad
        val p = Path().apply {
            moveTo(left, top)
            lineTo(turnX, top)
            arcTo(RectF(turnX - rad, top, turnX + rad, bottom), -90f, 180f)
            lineTo(left + w * 0.15f, bottom)
        }
        canvas.drawPath(p, paint)
        val a = h * 0.32f
        canvas.drawLine(left, top, left + a, top - a, paint)
        canvas.drawLine(left, top, left + a, top + a, paint)
    }
}
