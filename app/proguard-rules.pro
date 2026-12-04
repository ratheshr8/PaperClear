# PaperClear keeps processing local; keep public API for Compose stability.
-keepclassmembers class * extends android.app.Activity {
   public void *(android.view.View);
}
