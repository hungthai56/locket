package vn.hung.locket

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class Session(val base: String, val token: String)
class ApiError(val status: Int, message: String): Exception(message)
object Store {
 private fun prefs(c: Context) = c.getSharedPreferences("locket_private", Context.MODE_PRIVATE)
 fun session(c: Context): Session? {
  val p=prefs(c); val base=p.getString("base","").orEmpty(); val t=p.getString("token","").orEmpty()
  return if(base.isNotEmpty() && t.isNotEmpty()) Session(base,t) else null
 }
 fun base(c: Context)=prefs(c).getString("base","").orEmpty()
 fun save(c: Context,s: Session) { synchronized(this) { prefs(c).edit().putString("base",s.base).putString("token",s.token).remove("photo_id").remove("label").commit(); c.deleteFile("widget.jpg") } }
 fun clear(c: Context) { synchronized(this) { prefs(c).edit().remove("token").remove("photo_id").remove("label").commit(); c.deleteFile("widget.jpg") } }
 fun id(c: Context)=prefs(c).getLong("photo_id",0)
 fun label(c: Context)=prefs(c).getString("label","Mở Hung Locket để nhận ảnh").orEmpty()
 fun cache(c: Context,s: Session,id:Long,label:String,b:Bitmap): Boolean = synchronized(this) {
  if(session(c)!=s || id<id(c)) return@synchronized false
  c.openFileOutput("widget.jpg",Context.MODE_PRIVATE).use { b.compress(Bitmap.CompressFormat.JPEG,85,it) }
  prefs(c).edit().putLong("photo_id",id).putString("label",label).commit()
  true
 }
}
object Api {
 fun normalize(input: String): String {
  val u=Uri.parse(input.trim())
  require(u.scheme=="https" && !u.host.isNullOrBlank() && u.userInfo==null && u.query==null && u.fragment==null) {"Nhập URL HTTPS của index.php"}
  return if(u.path.orEmpty().endsWith(".php")) u.toString() else u.toString().trimEnd('/')+"/index.php"
 }
 private fun request(s:Session,action:String,body:JSONObject?=null,query:String=""):ByteArray {
  val c=URL(s.base+"?a="+action+query).openConnection() as HttpURLConnection
  try {
   c.connectTimeout=12000;c.readTimeout=60000;c.instanceFollowRedirects=false
   if(s.token.isNotBlank()) c.setRequestProperty("Authorization","Bearer "+s.token)
   if(body!=null) {
    c.requestMethod="POST";c.doOutput=true;c.setRequestProperty("Content-Type","application/json; charset=utf-8")
    val data=body.toString().toByteArray(Charsets.UTF_8);c.setFixedLengthStreamingMode(data.size);c.outputStream.use{it.write(data)}
   }
   val code=c.responseCode
   val bytes=(if(code in 200..299)c.inputStream else c.errorStream)?.use{it.readBytes()}?:ByteArray(0)
   if(code !in 200..299) throw ApiError(code,runCatching{JSONObject(String(bytes,Charsets.UTF_8)).getString("error")}.getOrDefault("Máy chủ HTTP "+code))
   return bytes
  } finally {c.disconnect()}
 }
 fun json(s:Session,action:String,body:JSONObject?=null,query:String="")=JSONObject(String(request(s,action,body,query),Charsets.UTF_8))
 fun image(s:Session,id:Long):Bitmap {
  val b=request(s,"image",query="&id="+id)
  return BitmapFactory.decodeByteArray(b,0,b.size)?:error("Không đọc được ảnh")
 }
 fun encode(b:Bitmap):String {
  val out=ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,82,out)
  return Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
 }
}
