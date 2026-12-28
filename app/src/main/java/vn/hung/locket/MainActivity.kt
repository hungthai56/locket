package vn.hung.locket

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

class MainActivity:ComponentActivity() {
 private val bg=Color.rgb(18,18,18)
 private val panel=Color.rgb(39,39,39)
 private val yellow=Color.rgb(255,214,93)
 private val io=Executors.newSingleThreadExecutor()
 private lateinit var root:LinearLayout
 private var provider:ProcessCameraProvider?=null
 private var capture:ImageCapture?=null
 private var lens=CameraSelector.LENS_FACING_BACK
 private var page=0
 private var busy=false
 private var historyBefore=0L
 private val pick=registerForActivityResult(ActivityResultContracts.GetContent()){u->if(u!=null)pickPhoto(u)}
 private val cameraPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted && Store.session(this)!=null)camera() else toast("Chưa cấp quyền camera")}
 private val notificationPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()){}
 override fun onCreate(savedInstanceState:Bundle?) {
  super.onCreate(savedInstanceState)
  if(Store.session(this)==null)login() else home()
 }
 override fun onDestroy(){provider?.unbindAll();io.shutdown();super.onDestroy()}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun shape(color:Int,r:Int=18)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat()}
 private fun toast(t:String)=Toast.makeText(this,t,Toast.LENGTH_LONG).show()
 private fun label(t:String,size:Float=16f)=TextView(this).apply{text=t;textSize=size;setTextColor(Color.WHITE);gravity=Gravity.CENTER_VERTICAL;setPadding(dp(4),dp(8),dp(4),dp(8))}
 private fun button(t:String,primary:Boolean=false,run:()->Unit)=Button(this).apply{
  text=t;isAllCaps=false;setTextColor(if(primary)bg else Color.WHITE);background=shape(if(primary)yellow else panel);setPadding(dp(12),dp(10),dp(12),dp(10));minHeight=dp(48)
  setOnClickListener{if(!busy)run()}
  layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)}
 }
 private fun field(hintText:String,password:Boolean=false)=EditText(this).apply{
  hint=hintText;setHintTextColor(Color.LTGRAY);setTextColor(Color.WHITE);background=shape(panel);setPadding(dp(14),dp(12),dp(14),dp(12));setSingleLine(true)
  inputType=if(password)129 else 1
  layoutParams=LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)}
 }
 private fun screen(title:String,back:Boolean=false) {
  page++;provider?.unbindAll();capture=null
  val scroll=ScrollView(this).apply{isFillViewport=true;setBackgroundColor(bg)}
  root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(48),dp(18),dp(38))}
  scroll.addView(root);setContentView(scroll)
  if(back)root.addView(button("‹  Trang chính"){home()})
  root.addView(label(title,30f).apply{setTextColor(yellow);gravity=Gravity.CENTER})
 }
 private fun <T> task(work:()->T,done:(T)->Unit) {
  if(busy)return
  busy=true;val old=page
  io.execute{
   val result=runCatching{work()}
   runOnUiThread{busy=false;if(!isFinishing && !isDestroyed && old==page)result.onSuccess(done).onFailure{toast(it.message?:"Có lỗi xảy ra");if(it is ApiError && it.status==401 && Store.session(this)!=null){Store.clear(this);PhotoWidget.update(this);login()}}}
  }
 }
 private fun login() {
  screen("hung locket.")
  root.addView(label("Khoảnh khắc nhỏ, gửi đến người bạn thương.",16f))
  val base=field("HTTPS máy chủ /locket/").apply{setText(Store.base(this@MainActivity))}
  val user=field("Tên đăng nhập");val pass=field("Mật khẩu",true)
  val name=field("Tên hiển thị (khi đăng ký)");val invite=field("Mã tham gia (khi đăng ký)",true)
  listOf(base,user,pass,name,invite).forEach{root.addView(it)}
  fun auth(register:Boolean) {
   val url=runCatching{Api.normalize(base.text.toString())}.getOrElse{toast(it.message?:"URL sai");return}
   val body=JSONObject().put("username",user.text.toString().trim()).put("password",pass.text.toString()).put("display_name",name.text.toString()).put("invite",invite.text.toString())
   task({Api.json(Session(url,""),if(register)"register" else "login",body)}){r->
    Store.save(this,Session(url,r.getString("token")));PhotoWidget.update(this);Sync.schedule(this);Sync.kick(this);Sync.registerPush(this)
    if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    home()
   }
  }
  root.addView(button("Đăng nhập",true){auth(false)})
  root.addView(button("Tạo tài khoản"){auth(true)})
  root.addView(label("Máy chủ riêng cần được cài đặt trước. Không nhập mật khẩu Google vào ứng dụng.",13f))
 }
 private fun session()=Store.session(this)?:error("Cần đăng nhập")
 private fun home() {
  screen("hung locket.")
  root.addView(label("Gửi một khoảnh khắc ✦",20f).apply{gravity=Gravity.CENTER})
  val photo=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;background=shape(panel,28);clipToOutline=true;setImageResource(R.drawable.ic_locket)}
  root.addView(photo,LinearLayout.LayoutParams(-1,dp(280)))
  runCatching{openFileInput("widget.jpg").use{BitmapFactory.decodeStream(it)}}.getOrNull()?.let{photo.setImageBitmap(it)}
  root.addView(label(Store.label(this),14f).apply{gravity=Gravity.CENTER})
  root.addView(button("◉  Chụp ảnh",true){camera()})
  root.addView(button("Chọn từ thư viện"){pick.launch("image/*")})
  root.addView(button("Bạn bè & mã kết bạn"){friends()})
  root.addView(button("Lịch sử khoảnh khắc"){history()})
  root.addView(button("Làm mới Widget"){Sync.kick(this);toast("Đã yêu cầu đồng bộ ảnh")})
  root.addView(button("Đăng xuất"){
   val s=session();task({Api.json(s,"logout",JSONObject())}){Store.clear(this);PhotoWidget.update(this);login()}
  })
  Sync.schedule(this);Sync.kick(this)
 }
 private fun camera() {
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){cameraPermission.launch(Manifest.permission.CAMERA);return}
  screen("Chụp ảnh",true)
  val current=page
  val preview=PreviewView(this).apply{scaleType=PreviewView.ScaleType.FILL_CENTER;implementationMode=PreviewView.ImplementationMode.COMPATIBLE;background=shape(panel,24);clipToOutline=true}
  root.addView(preview,LinearLayout.LayoutParams(-1,dp(340)))
  root.addView(button("●  Chụp",true){
   val cap=capture
   if(cap==null){toast("Camera đang mở");return@button}
   val f=File.createTempFile("capture-",".jpg",cacheDir)
   busy=true
   cap.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(),ContextCompat.getMainExecutor(this),object:ImageCapture.OnImageSavedCallback{
    override fun onImageSaved(r:ImageCapture.OutputFileResults){busy=false;if(current==page){task({try{decode(Uri.fromFile(f))}finally{f.delete()}}){compose(it)}}else f.delete()}
    override fun onError(e:ImageCaptureException){busy=false;f.delete();toast("Không chụp được ảnh: "+e.message)}
   })
  })
  root.addView(button("Đổi camera"){lens=if(lens==CameraSelector.LENS_FACING_BACK)CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK;camera()})
  val future=ProcessCameraProvider.getInstance(this)
  future.addListener({
   if(page!=current || isDestroyed)return@addListener
   runCatching{
    val p=future.get();provider=p;p.unbindAll()
    var selector=CameraSelector.Builder().requireLensFacing(lens).build()
    if(!p.hasCamera(selector))selector=if(lens==CameraSelector.LENS_FACING_FRONT)CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
    val pv=Preview.Builder().build().also{it.setSurfaceProvider(preview.surfaceProvider)}
    val cp=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
    p.bindToLifecycle(this,selector,pv,cp);capture=cp
   }.onFailure{toast("Không mở được camera: "+it.message)}
  },ContextCompat.getMainExecutor(this))
 }
 private fun pickPhoto(u:Uri){task({decode(u)}){compose(it)}}
 private fun decode(u:Uri):Bitmap {
  fun stream()=contentResolver.openInputStream(u)?:error("Không mở được ảnh")
  val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
  stream().use{BitmapFactory.decodeStream(it,null,bounds)}
  require(bounds.outWidth>0 && bounds.outHeight>0){"Ảnh không hợp lệ"}
  var sample=1
  while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2160)sample*=2
  val raw=stream().use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Không đọc được ảnh")
  val orientation=runCatching{stream().use{ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,1)}}.getOrDefault(1)
  val m=Matrix()
  when(orientation){2->m.setScale(-1f,1f);3->m.setRotate(180f);4->m.setScale(1f,-1f);5->{m.setRotate(90f);m.postScale(-1f,1f)};6->m.setRotate(90f);7->{m.setRotate(-90f);m.postScale(-1f,1f)};8->m.setRotate(-90f)}
  val oriented=Bitmap.createBitmap(raw,0,0,raw.width,raw.height,m,true)
  val side=minOf(oriented.width,oriented.height)
  val square=Bitmap.createBitmap(oriented,(oriented.width-side)/2,(oriented.height-side)/2,side,side)
  val size=minOf(side,1080)
  return Bitmap.createScaledBitmap(square,size,size,true)
 }
 private fun compose(b:Bitmap) {
  screen("Gửi khoảnh khắc",true)
  root.addView(ImageView(this).apply{setImageBitmap(b);scaleType=ImageView.ScaleType.FIT_CENTER;background=shape(panel);clipToOutline=true},LinearLayout.LayoutParams(-1,dp(280)))
  val caption=field("Viết vài lời…");root.addView(caption);root.addView(label("Gửi cho"))
  val s=session();task({Api.json(s,"friends").getJSONArray("friends")}){a->
   val selected=linkedSetOf<Long>()
   if(a.length()==0)root.addView(label("Chưa có bạn bè. Hãy thêm mã kết bạn trước."))
   for(i in 0 until a.length()){val f=a.getJSONObject(i);val id=f.getLong("id");root.addView(CheckBox(this).apply{text=f.getString("name");setTextColor(Color.WHITE);setOnCheckedChangeListener{_,checked->if(checked)selected.add(id) else selected.remove(id)}})}
   root.addView(button("Gửi ảnh",true){
    if(selected.isEmpty()){toast("Hãy chọn người nhận");return@button}
    val msg=caption.text.toString();val ids=JSONArray(selected.toList())
    task({Api.json(s,"send",JSONObject().put("image",Api.encode(b)).put("caption",msg).put("recipients",ids))}){toast("Đã gửi ảnh");home()}
   })
  }
 }
 private fun friends() {
  screen("Bạn bè",true)
  val s=session()
  task({Pair(Api.json(s,"me"),Api.json(s,"friends").getJSONArray("friends"))}){(me,a)->
   val code=me.getString("code")
   root.addView(label("Mã của "+me.getString("name")+": "+code,17f))
   root.addView(button("Sao chép mã"){
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Mã Hung Locket",code));toast("Đã sao chép")
   })
   val f=field("Nhập mã của bạn bè");root.addView(f)
   root.addView(button("Kết bạn",true){val value=f.text.toString();task({Api.json(s,"add_friend",JSONObject().put("code",value))}){friends()}})
   root.addView(label("Danh sách · "+a.length()))
   for(i in 0 until a.length())root.addView(label("♡  "+a.getJSONObject(i).getString("name")))
  }
 }
 private fun history(before:Long=0L) {
  screen("Khoảnh khắc",true);historyBefore=before
  val s=session();val query=if(before>0)"&before="+before else ""
  task({Api.json(s,"history",query=query).getJSONArray("photos")}){a->
   if(a.length()==0)root.addView(label("Chưa có ảnh."))
   for(i in 0 until a.length()){
    val p=a.getJSONObject(i);val id=p.getLong("id")
    root.addView(button(p.getString("sender")+" · "+p.optString("caption").ifBlank{"Khoảnh khắc"}+"\n"+p.optString("created_at")){showPhoto(s,id,p.optString("caption"))})
   }
   if(a.length()==30)root.addView(button("Ảnh cũ hơn"){history(a.getJSONObject(a.length()-1).getLong("id"))})
   if(before>0)root.addView(button("Về ảnh mới nhất"){history()})
  }
 }
 private fun showPhoto(s:Session,id:Long,msg:String) {
  screen("Khoảnh khắc",true)
  root.addView(button("‹ Lịch sử"){history(historyBefore)})
  task({Api.image(s,id)}){b->root.addView(ImageView(this).apply{setImageBitmap(b);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(-1,dp(340)));root.addView(label(msg))}
 }
}
