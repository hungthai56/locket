package vn.hung.locket

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

class PhotoWidget:AppWidgetProvider(){
 override fun onUpdate(c:Context,m:AppWidgetManager,ids:IntArray){update(c)}
 companion object{
  fun update(c:Context){
   val m=AppWidgetManager.getInstance(c)
   val ids=m.getAppWidgetIds(ComponentName(c,PhotoWidget::class.java))
   if(ids.isEmpty())return
   val v=RemoteViews(c.packageName,R.layout.photo_widget)
   val f=LocalPhotos.newest(c)
   val b=f?.let{LocalPhotos.decode(it,384)}
   if(b!=null && f!=null){
    v.setImageViewBitmap(R.id.widget_image,b)
    val caption=LocalPhotos.caption(c,f)
    v.setTextViewText(R.id.widget_label,caption)
    v.setViewVisibility(R.id.widget_label,if(caption.isBlank())View.GONE else View.VISIBLE)
   }else{
    v.setImageViewResource(R.id.widget_image,R.drawable.ic_locket)
    v.setTextViewText(R.id.widget_label,"Chạm để chụp ảnh")
    v.setViewVisibility(R.id.widget_label,View.VISIBLE)
   }
   v.setOnClickPendingIntent(R.id.widget_root,PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
   m.updateAppWidget(ids,v)
  }
 }
}
