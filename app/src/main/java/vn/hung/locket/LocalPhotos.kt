package vn.hung.locket

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object LocalPhotos {
 const val MAX_BYTES = 100_000
 const val MAX_EDGE = 1080
 private fun folder(c:Context)=File(c.filesDir,"photos").apply{mkdirs()}
 fun all(c:Context):List<File> = folder(c).listFiles()?.filter{it.isFile && it.extension=="jpg" && it.length() in 1..MAX_BYTES.toLong()}?.sortedByDescending{it.name}.orEmpty()
 fun newest(c:Context)=all(c).firstOrNull()
 fun total(c:Context)=all(c).sumOf{it.length()}
 fun date(f:File):String = SimpleDateFormat("dd/MM/yyyy · HH:mm",Locale.getDefault()).format(Date(f.name.substringBefore('-').toLongOrNull()?:f.lastModified()))
 private fun prefs(c:Context)=c.getSharedPreferences("local_captions",Context.MODE_PRIVATE)
 fun caption(c:Context,f:File)=prefs(c).getString(f.name,"").orEmpty()
 fun style(c:Context,f:File)=prefs(c).getString("style:"+f.name,"classic").orEmpty()
 fun favorite(c:Context,f:File)=prefs(c).getBoolean("favorite:"+f.name,false)
 fun toggleFavorite(c:Context,f:File):Boolean {
  val next=!favorite(c,f);prefs(c).edit().putBoolean("favorite:"+f.name,next).apply();return next
 }
 fun setCaption(c:Context,f:File,text:String,style:String){
  prefs(c).edit().putString(f.name,text.trim().take(120)).putString("style:"+f.name,style).apply()
 }
 fun pin(c:Context,f:File?){
  prefs(c).edit().putString("widget_pin",f?.name).apply()
 }
 fun pinned(c:Context,f:File)=prefs(c).getString("widget_pin",null)==f.name
 fun widgetPhoto(c:Context):File? = all(c).let{photos->photos.firstOrNull{pinned(c,it)}?:photos.firstOrNull()}
 fun stamp(f:File)=f.name.substringBefore('-').toLongOrNull()?:f.lastModified()
 fun month(f:File)=SimpleDateFormat("MM/yyyy",Locale.getDefault()).format(Date(stamp(f)))
 fun week(c:Context):List<File>{
  val today=java.time.LocalDate.now()
  val start=today.minusDays((today.dayOfWeek.value-1).toLong()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
  return all(c).filter{stamp(it)>=start}
 }
 fun filter(input:Bitmap,mode:String):Bitmap {
  if(mode=="original")return input
  val matrix=android.graphics.ColorMatrix()
  when(mode){
   "mono"->matrix.setSaturation(0f)
   "warm"->matrix.set(floatArrayOf(1.08f,0f,0f,0f,7f, 0f,1.01f,0f,0f,2f, 0f,0f,0.87f,0f,0f, 0f,0f,0f,1f,0f))
   "cool"->matrix.set(floatArrayOf(0.90f,0f,0f,0f,0f, 0f,1.02f,0f,0f,3f, 0f,0f,1.08f,0f,7f, 0f,0f,0f,1f,0f))
   "soft"->{matrix.setSaturation(0.78f);matrix.postConcat(android.graphics.ColorMatrix(floatArrayOf(.92f,0f,0f,0f,15f,0f,.92f,0f,0f,15f,0f,0f,.92f,0f,15f,0f,0f,0f,1f,0f)))}
   else->return input
  }
  val out=Bitmap.createBitmap(input.width,input.height,Bitmap.Config.ARGB_8888)
  val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{colorFilter=android.graphics.ColorMatrixColorFilter(matrix)}
  android.graphics.Canvas(out).drawBitmap(input,0f,0f,paint)
  return out
 }
 fun decode(f:File,maxEdge:Int=1080):Bitmap? {
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  BitmapFactory.decodeFile(f.path,bounds)
  var sample=1
  while(maxOf(bounds.outWidth,bounds.outHeight)/sample>maxEdge*2)sample*=2
  val b=BitmapFactory.decodeFile(f.path,BitmapFactory.Options().apply{inSampleSize=sample})?:return null
  return resize(b,maxEdge)
 }
 fun resize(b:Bitmap,maxEdge:Int):Bitmap {
  val scale=minOf(1f,maxEdge.toFloat()/maxOf(b.width,b.height))
  return if(scale==1f)b else Bitmap.createScaledBitmap(b,(b.width*scale).toInt().coerceAtLeast(1),(b.height*scale).toInt().coerceAtLeast(1),true)
 }
 fun square(b:Bitmap):Bitmap {
  val side=minOf(b.width,b.height)
  return resize(Bitmap.createBitmap(b,(b.width-side)/2,(b.height-side)/2,side,side),MAX_EDGE)
 }
 fun fromUri(c:Context,u:Uri):Bitmap {
  fun stream()=c.contentResolver.openInputStream(u)?:error("Không mở được ảnh")
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  stream().use{BitmapFactory.decodeStream(it,null,bounds)}
  require(bounds.outWidth>0 && bounds.outHeight>0){"Ảnh không hợp lệ"}
  var sample=1
  while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2160)sample*=2
  val raw=stream().use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Không đọc được ảnh")
  val orientation=runCatching{stream().use{ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)}}.getOrDefault(1)
  val m=Matrix()
  when(orientation){2->m.setScale(-1f,1f);3->m.setRotate(180f);4->m.setScale(1f,-1f);5->{m.setRotate(90f);m.postScale(-1f,1f)};6->m.setRotate(90f);7->{m.setRotate(-90f);m.postScale(-1f,1f)};8->m.setRotate(-90f)}
  return square(Bitmap.createBitmap(raw,0,0,raw.width,raw.height,m,true))
 }
 fun fromCamera(bytes:ByteArray,rotation:Int,mirror:Boolean):Bitmap {
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
  require(bounds.outWidth>0 && bounds.outHeight>0){"Ảnh camera không hợp lệ"}
  var sample=1
  while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2160)sample*=2
  val raw=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Không đọc được ảnh camera")
  val m=Matrix().apply{postRotate(rotation.toFloat());if(mirror)postScale(-1f,1f)}
  return square(Bitmap.createBitmap(raw,0,0,raw.width,raw.height,m,true))
 }
 // Strict ceiling, not an approximate target. No full-size file is written to disk.
 fun compressed(input:Bitmap):ByteArray {
  var b=square(input)
  while(true){
   for(q in intArrayOf(92,85,78,70,62,54,46,38,30,22,14,8)){
    val out=ByteArrayOutputStream()
    check(b.compress(Bitmap.CompressFormat.JPEG,q,out)){"Không nén được ảnh"}
    val data=out.toByteArray()
    if(data.size in 1..MAX_BYTES)return data
   }
   val side=minOf(b.width,b.height)
   check(side>32){"Không thể nén ảnh dưới 100 KB"}
   val next=(side*0.78f).toInt().coerceAtLeast(32)
   b=Bitmap.createScaledBitmap(b,next,next,true)
  }
 }
 @Synchronized fun save(c:Context,b:Bitmap,caption:String,style:String="classic"):File {
  val bytes=compressed(b)
  check(bytes.size<=MAX_BYTES)
  val dir=folder(c)
  val f=File(dir,"${System.currentTimeMillis()}-${UUID.randomUUID()}.jpg")
  val tmp=File(dir,f.name+".part")
  try{
   tmp.writeBytes(bytes)
   check(tmp.length()<=MAX_BYTES && tmp.renameTo(f)){"Không lưu được ảnh"}
   setCaption(c,f,caption,style)
   return f
  }finally{tmp.delete()}
 }
 @Synchronized fun delete(c:Context,f:File):Boolean {
  if(f.parentFile!=folder(c) || f.extension!="jpg")return false
  val ok=f.delete()
  if(ok){
   val edit=prefs(c).edit().remove(f.name).remove("style:"+f.name).remove("favorite:"+f.name)
   if(pinned(c,f))edit.remove("widget_pin")
   edit.apply()
  }
  return ok
 }
}
