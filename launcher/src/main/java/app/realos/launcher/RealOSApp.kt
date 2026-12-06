package app.realos.launcher

import app.realos.stream.StreamApp

class RealOSApp : StreamApp() {
    // Now Playing and the TV's Watch Next row open the home screen, which has the IPTV screens inside it.
    override val hostActivity get() = LauncherActivity::class.java
}
