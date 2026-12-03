package vadiole.bugged.ui.common

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.ImageView
import vadiole.bugged.R

class Badge(context: Context, icon: Int, container: Int, content: Int) : View(context) {
    private val cookie = CookieDrawable(container)
    private val glyph: Drawable = context.getDrawable(icon)!!.mutate()

    init {
        glyph.setTint(content)
    }

    fun tint(container: Int, content: Int) {
        cookie.color = container
        glyph.setTint(content)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cookie.setBounds(0, 0, w, h)
        val half = dp(12)
        glyph.setBounds(w / 2 - half, h / 2 - half, w / 2 + half, h / 2 + half)
    }

    override fun onDraw(canvas: Canvas) {
        cookie.draw(canvas)
        glyph.draw(canvas)
    }
}

class Icon(context: Context, icon: Int, tint: Int) : ImageView(context) {
    init {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(tint)
    }
}

class AppIcon(context: Context) : View(context) {
    private val icon = context.getDrawable(R.mipmap.ic_launcher) as? AdaptiveIconDrawable
    private val path = Path()
    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        path.rewind()
        path.addSquircle(rect, w * 0.25f)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        for (layer in listOf(icon?.background, icon?.foreground)) {
            layer?.setBounds(-w / 4, -h / 4, w * 5 / 4, h * 5 / 4)
            layer?.draw(canvas)
        }
        paint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(path, paint)
    }
}
