# R8 shrinks the release build; these keep what it can't see being used.

# Names stay readable, so stack traces in shared logs need no mapping file. Shrinking does
# the real work on size.
-dontobfuscate

# myCar hosts other apps' car screens: their templates arrive as Bundles, and the car
# library rebuilds them by class name and reflection. Any model class an app might send has to
# survive, used by myCar's code or not.
-keep class androidx.car.app.** { *; }

# Speech-to-text: the native library calls back into these classes by name.
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Shizuku UserService: instantiated by reflection inside Shizuku's privileged app_process.
-keep class io.github.sirionero.mycar.shizuku.ShizukuDisplayService { *; }
