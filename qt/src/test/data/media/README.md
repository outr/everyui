Half a second of a 440 Hz tone, and of FFmpeg's test pattern (64 by 48) with that tone, in each kind of file
`Platform.canPlay` knows, for QtCanPlaySpec. Made from nothing with the `ffmpeg` command (`-f lavfi -i
sine=frequency=440:sample_rate=48000:duration=0.5`, `-f lavfi -i testsrc=size=64x48:rate=10:duration=0.5`, each then with
its codec: libmp3lame, libopus, libvorbis, pcm_s16le, flac and aac; libx264, libvpx-vp9 and libtheora). `clip.m3u8` is an
HLS playlist of one segment, `clip0.ts`. Used by the spec alone, never carried by an artifact.
