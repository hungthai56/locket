package vn.hung.locket

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.camera.core.FocusMeteringAction
import java.util.concurrent.TimeUnit
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.util.concurrent.Executors

class MainActivity:ComponentActivity(){
 private val bg=Color.rgb(16,16,16)
 private val panel=Color.rgb(37,37,37)
 private val white=Color.rgb(248,248,248)
 private val muted=Color.rgb(163,163,163)
 private val yellow=Color.rgb(255,218,84)
 private val io=Executors.newSingleThreadExecutor()
 private lateinit var root:LinearLayout
 private var provider:ProcessCameraProvider?=null
 private var capture:ImageCapture?=null
 private var activeCamera:Camera?=null
 private var lens=CameraSelector.LENS_FACING_BACK
 private var flash=false
 private var page=0
 private var screenName="camera"
 private var busy=false
 private var historyLimit=60
 private var historyMode="all"
 private var monthFilter=""
 private var detailFiles:List<File> = emptyList()
 private val captionStyles=arrayOf("classic","yellow","light")
 private val captionNames=arrayOf("Đen","Vàng","Trắng")
 private fun captionLook(v:TextView,style:String){
  v.setTextColor(if(style=="classic")white else bg)
  v.background=round(when(style){"yellow"->yellow;"light"->white;else->0xAA101010.toInt()},20)
  v.setPadding(dp(14),dp(8),dp(14),dp(8))
 }
 private fun captionOverlay(frame:FrameLayout,text:String,style:String):TextView {
  val v=txt(text,16f).apply{maxLines=3;visibility=if(text.isBlank())View.GONE else View.VISIBLE}
  captionLook(v,style)
  frame.addView(v,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{setMargins(dp(12),dp(8),dp(12),dp(14))})
  return v
 }
 private fun optionRow(items:List<Pair<String,()->Unit>>){
  val r=row()
  for((name,click) in items){
   r.addView(action(name,false,click),LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(3),dp(3),dp(3),dp(3))})
  }
  addFull(r)
 }
 private fun share(f:File){
  if(!f.exists()){toast("Không tìm thấy ảnh");return}
  val uri=FileProvider.getUriForFile(this,packageName+".photos",f)
  val intent=Intent(Intent.ACTION_SEND).apply{
   type="image/jpeg";putExtra(Intent.EXTRA_STREAM,uri)
   clipData=android.content.ClipData.newRawUri("Locket",uri)
   addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  startActivity(Intent.createChooser(intent,"Chia sẻ khoảnh khắc"))
 }
 private val picker=registerForActivityResult(ActivityResultContracts.GetContent()){uri->if(uri!=null)runWork({LocalPhotos.fromUri(this,uri)}){review(it)}}
 private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)camera() else toast("Bạn có thể chọn ảnh từ thư viện nếu chưa cấp quyền camera.")}
 override fun onCreate(state:Bundle?){
  super.onCreate(state)
  // Remove only the previous online prototype's credentials and cache, not local photos.
  getSharedPreferences("locket_private",MODE_PRIVATE).edit().clear().apply()
  deleteFile("widget.jpg")
  WindowCompat.setDecorFitsSystemWindows(window,false)
  window.statusBarColor=bg;window.navigationBarColor=bg
  onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
   override fun handleOnBackPressed(){if(busy)return;when(screenName){"camera"->finish();"detail"->history();else->camera()}}
  })
  camera()
 }
 override fun onNewIntent(intent:Intent){super.onNewIntent(intent);if(!busy)camera()}
 override fun onDestroy(){provider?.unbindAll();io.shutdown();super.onDestroy()}
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 private fun round(color:Int,r:Int=24,stroke:Int?=null,sw:Int=2)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();if(stroke!=null)setStroke(dp(sw),stroke)}
 private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
 private fun txt(s:String,size:Float=16f,color:Int=white,medium:Boolean=true)=TextView(this).apply{
  text=s;textSize=size;setTextColor(color);gravity=Gravity.CENTER
  typeface=Typeface.create(if(medium)"sans-serif-medium" else "sans-serif",Typeface.NORMAL)
  includeFontPadding=false
 }
 private fun action(s:String,primary:Boolean=false,click:()->Unit)=txt(s,16f,if(primary)bg else white).apply{
  background=round(if(primary)yellow else panel,24);minHeight=dp(50);setPadding(dp(18),dp(12),dp(18),dp(12))
  isClickable=true;isFocusable=true;setOnClickListener{if(!busy)click()}
 }
 private fun spacer(h:Int)=View(this).apply{layoutParams=LinearLayout.LayoutParams(1,dp(h))}
 private fun weight()=View(this).apply{layoutParams=LinearLayout.LayoutParams(1,0,1f)}
 private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
 private fun col()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_HORIZONTAL}
 private fun addFull(v:View){root.addView(v,LinearLayout.LayoutParams(-1,-2))}
 private fun circle(kind:String,description:String,size:Int=48,click:()->Unit):IconButton=IconButton(this,kind).apply{
  contentDescription=description;layoutParams=LinearLayout.LayoutParams(dp(size),dp(size));isClickable=true;isFocusable=true
  setOnClickListener{if(!busy)click()}
 }
 private fun start(name:String,scroll:Boolean=false){
  page++;screenName=name;provider?.unbindAll();capture=null;activeCamera=null
  root=col().apply{setBackgroundColor(bg);setPadding(dp(16),dp(12),dp(16),dp(12))}
  val content:View=if(scroll)ScrollView(this).apply{isFillViewport=true;isVerticalScrollBarEnabled=false;addView(root,ViewGroup.LayoutParams(-1,-2))}else root
  val outer=FrameLayout(this).apply{setBackgroundColor(bg);addView(content,FrameLayout.LayoutParams(-1,-1))}
  ViewCompat.setOnApplyWindowInsetsListener(outer){v,insets->
   val i=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
   v.setPadding(i.left,i.top,i.right,i.bottom);insets
  }
  setContentView(outer);ViewCompat.requestApplyInsets(outer)
 }
 private fun top(title:String,left:String="back",leftDesc:String="Quay lại",leftClick:()->Unit={camera()},right:String="history",rightDesc:String="Lịch sử",rightClick:()->Unit={history()}){
  val h=row()
  h.addView(circle(left,leftDesc,44,leftClick))
  h.addView(txt(title,19f),LinearLayout.LayoutParams(0,dp(44),1f))
  h.addView(circle(right,rightDesc,44,rightClick))
  addFull(h)
 }
 private fun <T> runWork(work:()->T,done:(T)->Unit){
  if(busy)return
  busy=true;val old=page
  io.execute{
   val result=runCatching(work)
   runOnUiThread{busy=false;if(!isDestroyed && !isFinishing && old==page)result.onSuccess(done).onFailure{toast(it.message?:"Có lỗi xảy ra")}}
  }
 }
 private fun square():SquareFrame=SquareFrame(this).apply{background=round(panel,36);clipToOutline=true;layoutParams=LinearLayout.LayoutParams(-1,-2)}
 private fun photoView(b:Bitmap?)=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;if(b!=null)setImageBitmap(b)else setBackgroundColor(panel)}
 private fun camera(){
  start("camera")
  top("Locket",left="settings",leftDesc="Thông tin bộ nhớ",leftClick={settings()})
  root.addView(weight())
  val frame=square()
  val preview=PreviewView(this).apply{scaleType=PreviewView.ScaleType.FILL_CENTER;implementationMode=PreviewView.ImplementationMode.COMPATIBLE}
  frame.addView(preview,FrameLayout.LayoutParams(-1,-1));root.addView(frame)
  val zoom=ScaleGestureDetector(this,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
   override fun onScale(detector:ScaleGestureDetector):Boolean{
    val cam=activeCamera?:return false
    val z=cam.cameraInfo.zoomState.value?:return false
    cam.cameraControl.setZoomRatio((z.zoomRatio*detector.scaleFactor).coerceIn(z.minZoomRatio,z.maxZoomRatio))
    return true
   }
  })
  var multi=false
  var downX=0f;var downY=0f
  preview.setOnTouchListener{_,event->
   zoom.onTouchEvent(event)
   if(event.actionMasked==MotionEvent.ACTION_DOWN){multi=false;downX=event.x;downY=event.y}
   if(event.pointerCount>1)multi=true
   if(event.actionMasked==MotionEvent.ACTION_UP&&!multi&&kotlin.math.abs(event.x-downX)<dp(16)&&kotlin.math.abs(event.y-downY)<dp(16)){
    preview.performClick()
    val cam=activeCamera
    if(cam!=null){
     val point=preview.meteringPointFactory.createPoint(event.x,event.y)
     val action=FocusMeteringAction.Builder(point).setAutoCancelDuration(3,TimeUnit.SECONDS).build()
     if(cam.cameraInfo.isFocusMeteringSupported(action))cam.cameraControl.startFocusAndMetering(action)
    }
   }
   true
  }
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
   val prompt=action("Bật camera",true){permission.launch(Manifest.permission.CAMERA)}
   frame.addView(prompt,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
  }
  val overlay=FrameLayout.LayoutParams(dp(44),dp(44),Gravity.TOP or Gravity.END).apply{topMargin=dp(12);marginEnd=dp(12)}
  val flashButton=circle(if(flash)"flash_on" else "flash","Đèn flash",44){
   val cam=activeCamera
   if(cam?.cameraInfo?.hasFlashUnit()!=true){toast("Camera này không có flash");return@circle}
   flash=!flash
   capture?.flashMode=if(flash)ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
   frame.findViewWithTag<IconButton>("flash")?.setKind(if(flash)"flash_on" else "flash")
  }.apply{tag="flash"}
  frame.addView(flashButton,overlay)
  root.addView(spacer(26))
  val controls=row().apply{gravity=Gravity.CENTER}
  controls.addView(circle("gallery","Chọn ảnh",52){picker.launch("image/*")})
  controls.addView(View(this),LinearLayout.LayoutParams(dp(34),1))
  controls.addView(circle("shutter","Chụp ảnh",86){take()})
  controls.addView(View(this),LinearLayout.LayoutParams(dp(34),1))
  controls.addView(circle("flip","Đổi camera",52){lens=if(lens==CameraSelector.LENS_FACING_BACK)CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK;flash=false;camera()})
  addFull(controls)
  root.addView(weight())
  val history=txt("Lịch sử  ⌄",17f,white).apply{setPadding(0,dp(14),0,dp(18));setOnClickListener{if(!busy)history()}}
  addFull(history)
  if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED){
   val current=page
   val future=ProcessCameraProvider.getInstance(this)
   future.addListener({
    if(current!=page||isDestroyed)return@addListener
    runCatching{
     val p=future.get();provider=p;p.unbindAll()
     var selector=CameraSelector.Builder().requireLensFacing(lens).build()
     if(!p.hasCamera(selector)){
      lens=if(lens==CameraSelector.LENS_FACING_BACK)CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
      selector=CameraSelector.Builder().requireLensFacing(lens).build()
     }
     val pv=Preview.Builder().build().also{it.setSurfaceProvider(preview.surfaceProvider)}
     val cp=ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setFlashMode(if(flash)ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF).build()
     activeCamera=p.bindToLifecycle(this,selector,pv,cp);capture=cp
    }.onFailure{toast("Không mở được camera")}
   },ContextCompat.getMainExecutor(this))
  }
 }
 private fun take(){
  if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){permission.launch(Manifest.permission.CAMERA);return}
  val cp=capture?:run{toast("Camera đang mở");return}
  busy=true;val current=page;val mirror=lens==CameraSelector.LENS_FACING_FRONT
  cp.takePicture(io,object:ImageCapture.OnImageCapturedCallback(){
   override fun onCaptureSuccess(image:ImageProxy){
    val result=runCatching{
     val rotation=image.imageInfo.rotationDegrees
     val bytes=try{
      require(image.format==ImageFormat.JPEG){"Định dạng camera không được hỗ trợ"}
      val buffer=image.planes[0].buffer
      ByteArray(buffer.remaining()).also{buffer.get(it)}
     }finally{image.close()}
     LocalPhotos.fromCamera(bytes,rotation,mirror)
    }
    runOnUiThread{busy=false;if(current==page&&!isDestroyed&&!isFinishing)result.onSuccess{review(it)}.onFailure{toast(it.message?:"Không đọc được ảnh")}}
   }
   override fun onError(e:ImageCaptureException){runOnUiThread{busy=false;if(current==page)toast("Không chụp được ảnh")}}
  })
 }
 private fun review(b:Bitmap){
  start("review",true)
  top("Khoảnh khắc",left="close",leftDesc="Bỏ ảnh",right="empty",rightDesc="",rightClick={})
  root.addView(spacer(16))
  var selected=b
  var style="classic"
  val frame=square()
  val image=photoView(b);frame.addView(image,FrameLayout.LayoutParams(-1,-1))
  val overlay=captionOverlay(frame,"",style)
  root.addView(frame)
  root.addView(spacer(12))
  val filter=HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false}
  val filterRow=row()
  val names=listOf("Gốc" to "original","Ấm" to "warm","Lạnh" to "cool","B&W" to "mono","Mềm" to "soft")
  val chips=mutableListOf<TextView>()
  for((name,key) in names){
   val chip=action(name,key=="original"){
    runWork({LocalPhotos.filter(b,key)}){result->
     selected=result;image.setImageBitmap(result)
     chips.forEachIndexed{i,c->c.background=round(if(names[i].second==key)yellow else panel,24);c.setTextColor(if(names[i].second==key)bg else white)}
    }
   }
   chips.add(chip);filterRow.addView(chip,LinearLayout.LayoutParams(-2,-2).apply{marginEnd=dp(6)})
  }
  filter.addView(filterRow);addFull(filter)
  root.addView(spacer(10))
  val caption=EditText(this).apply{
   hint="Thêm chú thích…";setHintTextColor(muted);setTextColor(white);textSize=16f;gravity=Gravity.CENTER
   background=round(panel,24);setPadding(dp(16),dp(12),dp(16),dp(12));setSingleLine(true)
   filters=arrayOf(android.text.InputFilter.LengthFilter(120))
  }
  caption.doAfterTextChanged{value->overlay.text=value.toString();overlay.visibility=if(value.isNullOrBlank())View.GONE else View.VISIBLE}
  addFull(caption)
  optionRow(captionNames.indices.map{i->captionNames[i] to {style=captionStyles[i];captionLook(overlay,style)}})
  optionRow(listOf("♡" to {caption.append("♡")},"✨" to {caption.append("✨")},"☺" to {caption.append("☺")},"📍" to {caption.append("📍")}))
  root.addView(spacer(16))
  addFull(action("Lưu khoảnh khắc",true){
   val text=caption.text.toString();val photo=selected;val chosenStyle=style
   runWork({LocalPhotos.save(this,photo,text,chosenStyle)}){f->
    PhotoWidget.update(this);toast("Đã lưu • "+size(f));camera()
   }
  })
 }
 private fun size(f:File)=String.format(java.util.Locale.getDefault(),"%.1f KB",f.length()/1000.0)
 private fun history(){
  start("history",true);top("Lịch sử",right="camera",rightDesc="Chụp ảnh",rightClick={camera()})
  val library=LocalPhotos.all(this)
  root.addView(spacer(8))
  optionRow(listOf("Tất cả" to {historyMode="all";monthFilter="";historyLimit=60;history()},"♡ Yêu thích" to {historyMode="favorite";monthFilter="";historyLimit=60;history()},"Tuần này" to {historyMode="week";monthFilter="";historyLimit=60;history()}))
  val months=library.map{LocalPhotos.month(it)}.distinct()
  addFull(action(if(monthFilter.isBlank())"Chọn tháng" else "Tháng "+monthFilter){
   val choices=(listOf("Tất cả tháng")+months).toTypedArray()
   AlertDialog.Builder(this).setTitle("Khoảnh khắc theo tháng").setItems(choices){_,i->
    monthFilter=if(i==0)"" else choices[i];historyLimit=60;history()
   }.show()
  })
  val base=when(historyMode){"favorite"->library.filter{LocalPhotos.favorite(this,it)};"week"->LocalPhotos.week(this);else->library}
  val all=base.filter{monthFilter.isBlank()||LocalPhotos.month(it)==monthFilter}
  detailFiles=all
  val heading=when(historyMode){"favorite"->"Ảnh yêu thích";"week"->"Khoảnh khắc tuần này";else->"Tất cả khoảnh khắc"}
  root.addView(spacer(12));addFull(txt(heading+" · "+all.size,14f,muted,false));root.addView(spacer(14))
  if(all.isEmpty()){
   root.addView(spacer(60));addFull(txt("Chưa có ảnh",21f));root.addView(spacer(12));addFull(txt("Khoảnh khắc của bạn sẽ xuất hiện ở đây.",14f,muted,false));root.addView(spacer(24));addFull(action("Chụp ảnh",true){camera()});return
  }
  if(historyMode=="week")addFull(action("Xem lại tuần này",true){detail(all.last())})
  val current=page
  val slots=mutableListOf<Pair<File,ImageView>>()
  for(group in all.take(historyLimit).chunked(3)){
   val r=row()
   for(f in group){
    val item=SquareFrame(this).apply{background=round(panel,16);clipToOutline=true;isClickable=true;contentDescription=LocalPhotos.date(f);setOnClickListener{if(!busy)detail(f)}}
    val image=photoView(null);item.addView(image,FrameLayout.LayoutParams(-1,-1))
    if(LocalPhotos.favorite(this,f))item.addView(txt("♥",15f,yellow),FrameLayout.LayoutParams(dp(28),dp(28),Gravity.TOP or Gravity.END))
    r.addView(item,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(3),dp(3),dp(3),dp(3))});slots.add(f to image)
   }
   repeat(3-group.size){r.addView(View(this),LinearLayout.LayoutParams(0,1,1f).apply{setMargins(dp(3),0,dp(3),0)})}
   addFull(r)
  }
  if(all.size>historyLimit){root.addView(spacer(12));addFull(action("Xem thêm"){historyLimit+=60;history()})}
  io.execute{
   for((f,img) in slots){
    val bitmap=LocalPhotos.decode(f,240)
    runOnUiThread{if(current==page&&!isDestroyed&&bitmap!=null)img.setImageBitmap(bitmap)}
   }
  }
 }
 private fun detail(f:File){
  if(!f.exists()){history();return}
  start("detail",true)
  val sequence=detailFiles.filter{it.exists()}.let{if(f in it)it else LocalPhotos.all(this)}
  val index=sequence.indexOf(f)
  top(if(index>=0)"${index+1} / ${sequence.size}" else "Khoảnh khắc",leftClick={history()},right="trash",rightDesc="Xóa ảnh",rightClick={
   AlertDialog.Builder(this).setTitle("Xóa ảnh này?").setMessage("Ảnh sẽ bị xóa khỏi ứng dụng và không thể khôi phục.").setNegativeButton("Hủy",null).setPositiveButton("Xóa"){_,_->
    if(LocalPhotos.delete(this,f)){PhotoWidget.update(this);history()}else toast("Không xóa được ảnh")
   }.show()
  })
  root.addView(spacer(18));val frame=square();val image=photoView(null);frame.addView(image,FrameLayout.LayoutParams(-1,-1))
  val cap=LocalPhotos.caption(this,f);captionOverlay(frame,cap,LocalPhotos.style(this,f));root.addView(frame)
  var startX=0f;var startY=0f
  image.setOnTouchListener{_,event->
   when(event.actionMasked){
    MotionEvent.ACTION_DOWN->{startX=event.x;startY=event.y;true}
    MotionEvent.ACTION_MOVE->{if(kotlin.math.abs(event.x-startX)>dp(20))image.parent.requestDisallowInterceptTouchEvent(true);true}
    MotionEvent.ACTION_UP->{
     val dx=event.x-startX;val dy=event.y-startY
     if(!busy&&kotlin.math.abs(dx)>dp(45)&&kotlin.math.abs(dx)>kotlin.math.abs(dy)){
      val next=index+if(dx<0)1 else -1
      sequence.getOrNull(next)?.let{detail(it)}
     }else image.performClick()
     true
    }
    MotionEvent.ACTION_CANCEL->true
    else->true
   }
  }
  root.addView(spacer(12));addFull(txt(LocalPhotos.date(f),14f,muted,false))
  optionRow(listOf("‹  Mới hơn" to {sequence.getOrNull(index-1)?.let{detail(it)}},"Cũ hơn  ›" to {sequence.getOrNull(index+1)?.let{detail(it)}}))
  optionRow(listOf((if(LocalPhotos.favorite(this,f))"♥ Đã thích" else "♡ Yêu thích") to {
   LocalPhotos.toggleFavorite(this,f);detail(f)
  },"Chia sẻ" to {share(f)}))
  optionRow(listOf((if(LocalPhotos.pinned(this,f))"Bỏ ghim" else "Ghim Widget") to {
   LocalPhotos.pin(this,if(LocalPhotos.pinned(this,f))null else f);PhotoWidget.update(this);detail(f)
  },"Sửa chú thích" to {editCaption(f)}))
  root.addView(spacer(8));addFull(txt(size(f)+" / tối đa 100 KB",13f,muted,false))
  runWork({LocalPhotos.decode(f)?:error("Không đọc được ảnh")}){image.setImageBitmap(it)}
 }
 private fun editCaption(f:File){
  val content=col().apply{setPadding(dp(20),dp(12),dp(20),dp(8))}
  val input=EditText(this).apply{
   setText(LocalPhotos.caption(this@MainActivity,f));setTextColor(white);hint="Chú thích";setHintTextColor(muted)
   filters=arrayOf(android.text.InputFilter.LengthFilter(120))
  }
  content.addView(input,LinearLayout.LayoutParams(-1,-2))
  var selected=captionStyles.indexOf(LocalPhotos.style(this,f)).coerceAtLeast(0)
  val group=RadioGroup(this)
  captionNames.forEachIndexed{i,name->group.addView(RadioButton(this).apply{id=View.generateViewId();text=name;setTextColor(white);setOnClickListener{selected=i};isChecked=i==selected})}
  content.addView(group)
  AlertDialog.Builder(this).setTitle("Chỉnh chú thích").setView(content).setNegativeButton("Hủy",null).setPositiveButton("Lưu"){_,_->
   LocalPhotos.setCaption(this,f,input.text.toString(),captionStyles[selected]);PhotoWidget.update(this);detail(f)
  }.show()
 }
 private fun settings(){
  start("settings",true);top("Bộ nhớ",right="empty",rightDesc="",rightClick={})
  root.addView(spacer(36));addFull(txt("Locket",32f));root.addView(spacer(8));addFull(txt("v0.3.0 · Offline",14f,muted,false))
  root.addView(spacer(36));addFull(txt("${LocalPhotos.all(this).size} ảnh",26f));root.addView(spacer(8))
  addFull(txt(String.format(java.util.Locale.getDefault(),"%.2f MB",LocalPhotos.total(this)/1000000.0),18f,yellow))
  root.addView(spacer(26));addFull(txt("Mỗi ảnh tối đa 100 KB. Không lưu ảnh gốc. Không dùng Internet.",16f,muted,false))
  root.addView(spacer(24));addFull(txt("Ảnh nằm trong bộ nhớ riêng của ứng dụng. Gỡ app hoặc xóa dữ liệu sẽ làm mất ảnh.",14f,muted,false))
  root.addView(spacer(18));addFull(action("Widget · Thêm vào màn hình chính"){
   val manager=AppWidgetManager.getInstance(this)
   if(manager.isRequestPinAppWidgetSupported)manager.requestPinAppWidget(ComponentName(this,PhotoWidget::class.java),null,null)
   else toast("Nhấn giữ màn hình chính → Widget → Locket")
  })
  addFull(action("Widget · Luôn hiển thị ảnh mới nhất"){
   LocalPhotos.pin(this,null);PhotoWidget.update(this);toast("Đã chuyển sang ảnh mới nhất")
  })
  root.addView(spacer(26));addFull(action("Quay lại camera",true){camera()})
 }
 private class SquareFrame(c:Context):FrameLayout(c){
  override fun onMeasure(w:Int,h:Int){
   val size=MeasureSpec.getSize(w)
   super.onMeasure(MeasureSpec.makeMeasureSpec(size,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(size,MeasureSpec.EXACTLY))
  }
 }
 private inner class IconButton(c:Context,private var kind:String):View(c){
  private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
  fun setKind(k:String){kind=k;invalidate()}
  override fun onDraw(canvas:Canvas){
   super.onDraw(canvas)
   if(kind=="empty")return
   val sz=minOf(width,height).toFloat();canvas.save();canvas.translate((width-sz)/2,(height-sz)/2);canvas.scale(sz/48f,sz/48f)
   fun stroke(color:Int=white,w:Float=2.2f){p.color=color;p.strokeWidth=w;p.style=Paint.Style.STROKE}
   fun fill(color:Int){p.color=color;p.style=Paint.Style.FILL}
   fun line(x:Float,y:Float,a:Float,b:Float)=canvas.drawLine(x,y,a,b,p)
   fun path(vararg xy:Float){val q=Path();q.moveTo(xy[0],xy[1]);var i=2;while(i<xy.size){q.lineTo(xy[i],xy[i+1]);i+=2};canvas.drawPath(q,p)}
   if(kind=="shutter"){
    stroke(yellow,2.6f);canvas.drawCircle(24f,24f,21f,p);fill(white);canvas.drawCircle(24f,24f,17.6f,p);canvas.restore();return
   }
   fill(if(kind.startsWith("flash"))0xB0222222.toInt() else panel);canvas.drawCircle(24f,24f,22f,p);stroke()
   when(kind){
    "close"->{line(17f,17f,31f,31f);line(31f,17f,17f,31f)}
    "back"->{path(27f,15f,18f,24f,27f,33f)}
    "history"->{canvas.drawCircle(24f,24f,10f,p);path(24f,18f,24f,24f,29f,27f)}
    "settings"->{canvas.drawCircle(24f,24f,10f,p);canvas.drawCircle(24f,24f,3f,p);line(24f,11f,24f,14f);line(24f,34f,24f,37f);line(11f,24f,14f,24f);line(34f,24f,37f,24f)}
    "gallery"->{canvas.drawRoundRect(13f,14f,35f,34f,4f,4f,p);canvas.drawCircle(28f,20f,2f,p);path(14f,30f,21f,23f,26f,28f,30f,25f,34f,29f)}
    "camera"->{canvas.drawRoundRect(13f,17f,35f,33f,4f,4f,p);canvas.drawCircle(24f,25f,5f,p);path(19f,17f,21f,14f,27f,14f,29f,17f)}
    "flip"->{canvas.drawArc(14f,14f,34f,34f,205f,145f,false,p);path(29f,14f,34f,16f,33f,21f);canvas.drawArc(14f,14f,34f,34f,25f,145f,false,p);path(19f,34f,14f,32f,15f,27f)}
    "flash","flash_on"->{if(kind=="flash_on")stroke(yellow);path(26f,12f,16f,25f,23f,25f,22f,36f,32f,22f,25f,22f,26f,12f);if(kind=="flash")line(14f,13f,34f,35f)}
    "trash"->{line(13f,17f,35f,17f);path(17f,18f,19f,34f,29f,34f,31f,18f);path(21f,16f,21f,13f,27f,13f,27f,16f);line(23f,22f,23f,30f);line(26f,22f,26f,30f)}
   }
   canvas.restore()
  }
 }
}
