package cz.radekvlk.voidvanguard.ui

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.FoldPosture

@Composable
fun rememberFoldLayoutInfo(activity: Activity): FoldLayoutInfo {
    val configuration = LocalConfiguration.current
    val isWideScreen = configuration.screenWidthDp >= 580

    var hingeFeature by remember { mutableStateOf<FoldingFeature?>(null) }

    LaunchedEffect(activity) {
        WindowInfoTracker.getOrCreate(activity)
            .windowLayoutInfo(activity)
            .collect { layoutInfo ->
                hingeFeature = layoutInfo.displayFeatures
                    .filterIsInstance<FoldingFeature>()
                    .firstOrNull()
            }
    }

    val fold = hingeFeature
    return if (fold != null &&
        fold.state == FoldingFeature.State.HALF_OPENED &&
        fold.orientation == FoldingFeature.Orientation.HORIZONTAL
    ) {
        FoldLayoutInfo(
            posture = FoldPosture.FLEX_TABLETOP,
            hingeTopPx = fold.bounds.top,
            hingeBottomPx = fold.bounds.bottom,
            isWideScreen = true
        )
    } else if (isWideScreen) {
        FoldLayoutInfo(
            posture = FoldPosture.UNFOLDED_WIDE,
            hingeTopPx = 0,
            hingeBottomPx = 0,
            isWideScreen = true
        )
    } else {
        FoldLayoutInfo(
            posture = FoldPosture.FOLDED_COVER,
            hingeTopPx = 0,
            hingeBottomPx = 0,
            isWideScreen = false
        )
    }
}
