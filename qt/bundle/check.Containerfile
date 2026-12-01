# The Qt bundle's check (project/QtBundleCheck.scala): a desktop of a current distribution (Arch Linux, whose C library
# is as new as the build machine's, so a binary linked here runs) with no Qt at all, where a bundle must start from
# what it carries: Xvfb and a headless Weston for X11 and Wayland, D-Bus, xdotool for keys typed into Xvfb, the
# desktop portal with its GTK backend for the file chooser, and IBus and fcitx5 for typing through an input method.
# What Qt WebEngine and Qt's xcb and Wayland platforms need of the system is here as any desktop has it.
FROM docker.io/library/archlinux:latest
RUN sed -i 's/^#DisableSandbox/DisableSandbox/' /etc/pacman.conf \
 && pacman -Syu --noconfirm --needed xorg-server-xvfb xorg-xauth xdotool weston dbus ibus fcitx5 \
    xdg-desktop-portal xdg-desktop-portal-gtk libxkbcommon-x11 xcb-util-cursor xcb-util-image xcb-util-keysyms \
    xcb-util-renderutil xcb-util-wm libxcomposite libxdamage libxrandr libxkbfile libxshmfence libxtst nss nspr \
    alsa-lib libpulse mesa libglvnd fontconfig ttf-dejavu curl glib2 wayland libdrm procps-ng \
 && pacman -Scc --noconfirm \
 && dbus-uuidgen --ensure=/etc/machine-id
