# The oldest distribution the Qt backend supports, Ubuntu 24.04 LTS (Qt 6.4.2): everyui-qt-jvm-natives' libraries are
# built here (project/QtFloor.scala), so that they run on every Qt from 6.4 on; the quick renderer's shaders baked here by
# its qsb and rcc (qt6-shader-baker, qt6-base-dev-tools); Qt PDF for everyui-qt-media's PdfView (qt6-pdf-dev); and
# with GStreamer's plugins, a font, a D-Bus daemon, Xvfb and PulseAudio (a null sink, so a check's sound is heard by
# nothing), the JVM backend is walked here too, on the floor's own Qt.
FROM docker.io/library/ubuntu:24.04
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
    g++ pkg-config binutils qt6-base-dev qt6-base-dev-tools qt6-svg-dev qt6-declarative-dev qt6-shader-baker \
    qt6-multimedia-dev qt6-webengine-dev qt6-pdf-dev \
    gstreamer1.0-plugins-base gstreamer1.0-plugins-good fonts-dejavu-core dbus xvfb xauth ca-certificates pulseaudio \
 && rm -rf /var/lib/apt/lists/*
