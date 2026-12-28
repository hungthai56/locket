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
 @Synchronized fun save(c:Context,b:Bitmap,caption:String):File {
  val bytes=compressed(b)
  check(bytes.size<=MAX_BYTES)
  val dir=folder(c)
  val f=File(dir,"${System.currentTimeMillis()}-${UUID.randomUUID()}.jpg")
  val tmp=File(dir,f.name+".part")
  try{
   tmp.writeBytes(bytes)
   check(tmp.length()<=MAX_BYTES && tmp.renameTo(f)){"Không lưu được ảnh"}
   prefs(c).edit().putString(f.name,caption.trim().take(120)).apply()
   return f
  }finally{tmp.delete()}
 }
 @Synchronized fun delete(c:Context,f:File):Boolean {
  if(f.parentFile!=folder(c) || f.extension!="jpg")return false
  val ok=f.delete()
  if(ok)prefs(c).edit().remove(f.name).apply()
  return ok
 }
}
