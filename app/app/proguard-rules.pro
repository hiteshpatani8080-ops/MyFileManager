# Keep AndroidX Activity, Biometric, RecyclerView, and ViewPager2 reflection/view classes
-keep class androidx.activity.** { *; }
-keep class androidx.biometric.** { *; }
-keep class androidx.recyclerview.widget.** { *; }
-keep class androidx.viewpager2.widget.** { *; }

# Keep MainActivity and nested adapters/views used by layout/reflection
-keep class com.myfilemanager.app.MainActivity { *; }
-keep class com.myfilemanager.app.MainActivity$* { *; }