package com.arrowescape.game.ui

import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Small native ad card (icon, "Ad" badge, headline, call-to-action), built from plain views because AdMob tracks clicks
 * through [NativeAdView]. AdChoices is added by the SDK in the top-right corner. [onGone] runs when it leaves the screen.
 */
@Composable
fun NativeAdCard(ad: NativeAd, onGone: (NativeAd) -> Unit, modifier: Modifier = Modifier) {
    DisposableEffect(ad) { onDispose { onGone(ad) } }
    val ink = MaterialTheme.colorScheme.onSurface.toArgb()
    val badgeColor = LocalLook.current.gold.toArgb()
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = { ctx ->
            val dp = ctx.resources.displayMetrics.density
            fun px(v: Int) = (v * dp).toInt()
            val icon = ImageView(ctx).apply { layoutParams = LinearLayout.LayoutParams(px(44), px(44)) }
            val badge = TextView(ctx).apply {
                text = "Ad"; textSize = 10f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFF1B2133.toInt())
                setBackgroundColor(badgeColor); setPadding(px(4), 0, px(4), 0)
            }
            val headline = TextView(ctx).apply { textSize = 14f; setTextColor(ink); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
            val texts = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(10); marginEnd = px(8) }
                addView(badge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(headline)
            }
            val cta = Button(ctx).apply { textSize = 13f; isAllCaps = false; minWidth = 0; minimumWidth = 0 }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(8), px(8), px(8), px(8))
                addView(icon); addView(texts); addView(cta)
            }
            NativeAdView(ctx).apply { addView(row); headlineView = headline; iconView = icon; callToActionView = cta }
        },
        update = { view ->
            (view.headlineView as TextView).text = ad.headline
            (view.iconView as ImageView).apply {
                setImageDrawable(ad.icon?.drawable); visibility = if (ad.icon == null) View.GONE else View.VISIBLE
            }
            (view.callToActionView as Button).apply {
                text = ad.callToAction; visibility = if (ad.callToAction == null) View.GONE else View.VISIBLE
            }
            view.setNativeAd(ad)
        },
    )
}
