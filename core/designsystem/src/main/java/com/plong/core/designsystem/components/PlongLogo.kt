package com.plong.core.designsystem.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plong.core.designsystem.R

/**
 * Main Plong liquid glass brand emblem on a pure transparent background so it blends cleanly
 * across both Light and Dark themes.
 */
@Composable
fun PlongLogo(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    contentDescription: String? = "Logo Plong",
) {
    Image(
        painter = painterResource(id = R.drawable.plong_logo),
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}
