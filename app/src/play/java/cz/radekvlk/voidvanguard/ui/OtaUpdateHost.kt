package cz.radekvlk.voidvanguard.ui

import androidx.compose.runtime.Composable
import cz.radekvlk.voidvanguard.model.PlayerProfile

@Composable
fun OtaUpdateHost(profile: PlayerProfile, onDismiss: () -> Unit) {
    // GitHub OTA updates are disabled in the Google Play distribution flavor.
}
