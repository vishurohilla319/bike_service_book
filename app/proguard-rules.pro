# Keep Gson data models and enums
-keep class com.mybikeservicebook.app.data.model.** { *; }
-keep class com.mybikeservicebook.app.data.remote.NeonFileRef { *; }
-keep class com.mybikeservicebook.app.notifications.ReminderWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keepattributes *Annotation*, Signature
