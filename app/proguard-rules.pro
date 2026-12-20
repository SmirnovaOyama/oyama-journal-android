# The widgets' library brings in WorkManager, which makes these by reflection: its database as the app
# starts, and an input merger for each piece of work, a widget's drawing among them. The libraries' own
# rules keep the classes and not their constructors. Without the first the app can't open, and without
# the second a widget never stops loading.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
# Glance remembers which widget on the home screen is which by its class's name. Without this the two are
# made one class, and drawing the Session widget again draws it over Shortcuts too.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
