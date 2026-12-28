package vn.hung.locket

import android.Manifest
import android.app.*
import android.appwidget.*
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class PhotoWidget: AppWidgetProvider() {
 override fun onUpdate(c:Context,m:AppWidgetManager,ids:IntArray) { update(c);Sync.schedule(c);Sync.kick(c) }
 companion object {
  fun update(c:Context) {
   val m=AppWidgetManager.getInstance(c)
   val ids=m.getAppWidgetIds(ComponentName(c,PhotoWidget::class.java))
   val views=RemoteViews(c.packageName,R.layout.photo_widget)
   val bitmap=runCatching{c.openFileInput("widget.jpg").use{BitmapFactory.decodeStream(it)}}.getOrNull()
   if(bitmap!=null && Store.session(c)!=null) views.setImageViewBitmap(R.id.widget_image,bitmap) else views.setImageViewResource(R.id.widget_image,R.drawable.ic_locket)
   views.setTextViewText(R.id.widget_label,Store.label(c))
   val p=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
   views.setOnClickPendingIntent(R.id.widget_root,p)
   m.updateAppWidget(ids,views)
  }
 }
}
object Sync {
 private fun constraints()=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
 fun schedule(c:Context) {
  WorkManager.getInstance(c).enqueueUniquePeriodicWork("locket-periodic",ExistingPeriodicWorkPolicy.KEEP,PeriodicWorkRequestBuilder<PhotoSyncWorker>(15,TimeUnit.MINUTES).setConstraints(constraints()).build())
 }
 fun kick(c:Context) {
  WorkManager.getInstance(c).enqueueUniqueWork("locket-now",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<PhotoSyncWorker>().setConstraints(constraints()).build())
 }
 fun registerPush(c:Context) {
  if(FirebaseApp.getApps(c).isEmpty())return
  FirebaseMessaging.getInstance().token.addOnSuccessListener { t ->
   if(Store.session(c)!=null) WorkManager.getInstance(c).enqueue(OneTimeWorkRequestBuilder<DeviceWorker>().setInputData(workDataOf("token" to t)).setConstraints(constraints()).build())
  }
 }
 fun notify(c:Context,id:Long,label:String) {
  if(Build.VERSION.SDK_INT>=33 && ContextCompat.checkSelfPermission(c,Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return
  val n=c.getSystemService(NotificationManager::class.java)
  n.createNotificationChannel(NotificationChannel("photos","Ảnh mới",NotificationManager.IMPORTANCE_DEFAULT))
  val p=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  n.notify(id.toInt(),NotificationCompat.Builder(c,"photos").setSmallIcon(R.drawable.ic_locket).setContentTitle("Hung Locket • Ảnh mới").setContentText(label).setContentIntent(p).setAutoCancel(true).build())
 }
}
class PhotoSyncWorker(c:Context,p:WorkerParameters):Worker(c,p) {
 override fun doWork():Result {
  val c=applicationContext;val s=Store.session(c)?:return Result.success()
  return try {
   val photo=Api.json(s,"latest").optJSONObject("photo")?:return Result.success()
   val id=photo.getLong("id")
   if(id>Store.id(c) || !c.getFileStreamPath("widget.jpg").exists()) {
    val bitmap=Api.image(s,id)
    val scale=minOf(1f,384f/maxOf(bitmap.width,bitmap.height))
    val small=Bitmap.createScaledBitmap(bitmap,(bitmap.width*scale).toInt().coerceAtLeast(1),(bitmap.height*scale).toInt().coerceAtLeast(1),true)
    val label=photo.optString("sender")+" · "+photo.optString("caption").ifBlank{"Ảnh mới"}
    if(Store.cache(c,s,id,label,small)) {PhotoWidget.update(c);Sync.notify(c,id,label)}
   }
   Result.success()
  } catch(e:ApiError){if(e.status==401)Result.failure() else Result.retry()} catch(e:Exception){Result.retry()}
 }
}
class DeviceWorker(c:Context,p:WorkerParameters):Worker(c,p) {
 override fun doWork():Result {
  val s=Store.session(applicationContext)?:return Result.success()
  return try {Api.json(s,"device",JSONObject().put("push_token",inputData.getString("token").orEmpty()));Result.success()}
  catch(e:ApiError){if(e.status==401)Result.failure() else Result.retry()}catch(e:Exception){Result.retry()}
 }
}
class PushService:FirebaseMessagingService() {
 override fun onMessageReceived(message:RemoteMessage) {if(message.data["type"]=="photo")Sync.kick(this)}
 override fun onNewToken(token:String) {Sync.registerPush(this)}
}
