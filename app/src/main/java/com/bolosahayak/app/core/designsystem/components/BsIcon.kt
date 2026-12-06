package com.bolosahayak.app.core.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bolosahayak.app.R
import com.bolosahayak.app.core.designsystem.theme.BsColors

/** The 34 icons from the Figma "Icons" section (Lucide-style, 2px stroke). */
enum class BsIcon(@DrawableRes val res: Int) {
    Mic(R.drawable.ic_mic),
    Phone(R.drawable.ic_phone),
    Shield(R.drawable.ic_shield),
    Sprout(R.drawable.ic_sprout),
    Train(R.drawable.ic_train),
    Message(R.drawable.ic_message),
    File(R.drawable.ic_file),
    Globe(R.drawable.ic_globe),
    Bell(R.drawable.ic_bell),
    ChevronRight(R.drawable.ic_chevron_right),
    ChevronLeft(R.drawable.ic_chevron_left),
    X(R.drawable.ic_x),
    Home(R.drawable.ic_home),
    Folder(R.drawable.ic_folder),
    User(R.drawable.ic_user),
    Sliders(R.drawable.ic_sliders),
    Keyboard(R.drawable.ic_keyboard),
    Check(R.drawable.ic_check),
    Camera(R.drawable.ic_camera),
    Clock(R.drawable.ic_clock),
    Lock(R.drawable.ic_lock),
    Sparkle(R.drawable.ic_sparkle),
    Send(R.drawable.ic_send),
    Alert(R.drawable.ic_alert),
    Edit(R.drawable.ic_edit),
    Share(R.drawable.ic_share),
    Flag(R.drawable.ic_flag),
    Volume(R.drawable.ic_volume),
    Copy(R.drawable.ic_copy),
    Trash(R.drawable.ic_trash),
    Stop(R.drawable.ic_stop),
    Play(R.drawable.ic_play),
    Link(R.drawable.ic_link),
    WifiOff(R.drawable.ic_wifi_off),
}

@Composable
fun BsIconImage(
    icon: BsIcon,
    modifier: Modifier = Modifier,
    tint: Color = BsColors.TextPrimary,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    Icon(
        painter = painterResource(icon.res),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}
