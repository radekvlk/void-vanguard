package cz.radekvlk.voidvanguard.ui

import androidx.compose.runtime.Composable
import cz.radekvlk.voidvanguard.model.PlayerProfile

@Composable
fun OtaUpdateHost(profile: PlayerProfile, onDismiss: () -> Unit) {
    OtaUpdateDialog(profile = profile, onDismiss = onDismiss)
}
