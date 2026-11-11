`libtweak.so` is unmodified, extracted from an OpenMemories-Tweak release apk (MIT, ma1co; notice in `third_party/LICENSES/OpenMemories-Tweak.txt`).

sha256 `0c5f7b90107a0b9248ed0df50cea0e4d3824f8b53e0785bad1272d3a00ec2d20`

HDMI Fix only uses `Java_com_github_ma1co_openmemories_tweak_Shell_nativeExec`, which hands a command to the camera's root daemon. That is why `src/com/github/ma1co/openmemories/tweak/Shell.java` keeps upstream's class name. The main app (`app/`) builds its own equivalent from `app/jni/tweak.c`.
