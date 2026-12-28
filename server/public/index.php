<?php
declare(strict_types=1);
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
header('Content-Type: application/json; charset=utf-8');
function reply(array $data, int $status=200): never {
 http_response_code($status); echo json_encode($data, JSON_UNESCAPED_UNICODE | JSON_INVALID_UTF8_SUBSTITUTE); exit;
}
function fail(string $message,int $status=400): never { reply(['ok'=>false,'error'=>$message],$status); }
function http(string $url,array $headers=[],?string $body=null,string $method='GET'): array {
 $h=curl_init($url);
 curl_setopt_array($h,[CURLOPT_RETURNTRANSFER=>true,CURLOPT_HTTPHEADER=>$headers,CURLOPT_CUSTOMREQUEST=>$method,CURLOPT_CONNECTTIMEOUT=>10,CURLOPT_TIMEOUT=>35,CURLOPT_FOLLOWLOCATION=>false]);
 if($body!==null) curl_setopt($h,CURLOPT_POSTFIELDS,$body);
 $r=curl_exec($h); $status=curl_getinfo($h,CURLINFO_RESPONSE_CODE); curl_close($h);
 if($r===false) throw new RuntimeException('Upstream connection failed');
 return [$status,$r];
}
function googleToken(array $c): string {
 [$status,$body]=http('https://oauth2.googleapis.com/token',['Content-Type: application/x-www-form-urlencoded'],http_build_query([
 'client_id'=>$c['google_client_id'],'client_secret'=>$c['google_client_secret'],'refresh_token'=>$c['google_refresh_token'],'grant_type'=>'refresh_token'
 ]),'POST');
 $v=json_decode($body,true);
 if($status!==200 || empty($v['access_token'])) throw new RuntimeException('Drive OAuth failed');
 return $v['access_token'];
}
function driveUpload(array $c,string $bytes): string {
 $token=googleToken($c); $boundary='hung'.bin2hex(random_bytes(18));
 $meta=['name'=>'locket-'.bin2hex(random_bytes(16)).'.jpg','mimeType'=>'image/jpeg'];
 if(!empty($c['drive_folder_id'])) $meta['parents']=[$c['drive_folder_id']];
 $body="--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".json_encode($meta)."\r\n--$boundary\r\nContent-Type: image/jpeg\r\n\r\n".$bytes."\r\n--$boundary--\r\n";
 [$status,$raw]=http('https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id',["Authorization: Bearer $token","Content-Type: multipart/related; boundary=$boundary"],$body,'POST');
 $v=json_decode($raw,true); if($status<200 || $status>=300 || empty($v['id'])) throw new RuntimeException('Drive upload failed');
 return $v['id'];
}
function driveDelete(array $c,string $id): void {
 try { http('https://www.googleapis.com/drive/v3/files/'.rawurlencode($id),['Authorization: Bearer '.googleToken($c)],null,'DELETE'); } catch(Throwable $e){ error_log('Locket orphan upload: '.$id); }
}
function b64url(string $s): string {return rtrim(strtr(base64_encode($s),'+/','-_'),'=');}
function notify(array $c,PDO $db,array $ids): void {
 if(empty($c['firebase_credentials'])) return;
 try {
 $sa=json_decode(file_get_contents($c['firebase_credentials']),true,512,JSON_THROW_ON_ERROR);
 $now=time(); $jwt=b64url(json_encode(['alg'=>'RS256','typ'=>'JWT'])).'.'.b64url(json_encode(['iss'=>$sa['client_email'],'scope'=>'https://www.googleapis.com/auth/firebase.messaging','aud'=>'https://oauth2.googleapis.com/token','iat'=>$now,'exp'=>$now+3600]));
 if(!openssl_sign($jwt,$sig,$sa['private_key'],OPENSSL_ALGO_SHA256)) return;
 [$status,$raw]=http('https://oauth2.googleapis.com/token',['Content-Type: application/x-www-form-urlencoded'],http_build_query(['grant_type'=>'urn:ietf:params:oauth:grant-type:jwt-bearer','assertion'=>$jwt.'.'.b64url($sig)]),'POST');
 $token=json_decode($raw,true)['access_token']??null; if($status!==200 || !$token) return;
 $st=$db->prepare('SELECT DISTINCT push_token FROM sessions WHERE push_token IS NOT NULL AND user_id IN ('.implode(',',array_fill(0,count($ids),'?')).')'); $st->execute($ids);
 foreach($st->fetchAll(PDO::FETCH_COLUMN) as $device) {
 [$status,$raw]=http('https://fcm.googleapis.com/v1/projects/'.rawurlencode($sa['project_id']).'/messages:send',['Authorization: Bearer '.$token,'Content-Type: application/json'],json_encode(['message'=>['token'=>$device,'data'=>['type'=>'photo'],'android'=>['priority'=>'HIGH']]]),'POST');
 if($status===404){$q=$db->prepare('UPDATE sessions SET push_token=NULL WHERE push_token=?');$q->execute([$device]);}
 }
 } catch(Throwable $e){error_log('Locket push failed');}
}
function query(PDO $db,string $sql,array $args=[]): PDOStatement { $st=$db->prepare($sql);$st->execute($args);return $st; }
function limitLogin(PDO $db,string $key): void {
 $bucket=hash('sha256',$key); $now=time();
 query($db,'INSERT INTO login_limits(bucket,attempts,expires_at) VALUES(?,1,?) ON DUPLICATE KEY UPDATE attempts=IF(expires_at<? ,1,attempts+1),expires_at=IF(expires_at<? ,VALUES(expires_at),expires_at)',[$bucket,$now+900,$now,$now]);
 if((int)query($db,'SELECT attempts FROM login_limits WHERE bucket=?',[$bucket])->fetchColumn()>25) fail('Thử lại sau 15 phút.',429);
}
function textField(array $b,string $key,int $max): string {
 $v=$b[$key]??''; if(!is_string($v)||mb_strlen($v)>$max) fail('Dữ liệu không hợp lệ.'); return trim($v);
}
try {
 $action=$_GET['a']??'health'; $method=$_SERVER['REQUEST_METHOD'];
 if($action==='health'){reply(['ok'=>true,'service'=>'hung-locket','version'=>'0.1.0']);}
 if(empty($_SERVER['HTTPS']) || $_SERVER['HTTPS']==='off') fail('HTTPS required',403);
 $configPath=getenv('HUNG_LOCKET_CONFIG') ?: dirname($_SERVER['DOCUMENT_ROOT']).'/hung-locket-config.php';
 if(!is_file($configPath)) fail('Máy chủ chưa cấu hình.',503);
 $c=require $configPath;
 $db=new PDO($c['dsn'],$c['db_user'],$c['db_password'],[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION,PDO::ATTR_DEFAULT_FETCH_MODE=>PDO::FETCH_ASSOC,PDO::ATTR_EMULATE_PREPARES=>false]);
 $db->exec("SET time_zone='+00:00'");
 $read=['friends','history','latest','image','me'];
 if($method!==(in_array($action,$read,true)?'GET':'POST')) fail('Method not allowed',405);
 $b=[];
 if($method==='POST'){
 if((int)($_SERVER['CONTENT_LENGTH']??0)>4500000) fail('Ảnh quá lớn.',413);
 $raw=file_get_contents('php://input',false,null,0,4500001); if(strlen($raw)>4500000) fail('Ảnh quá lớn.',413);
 $b=json_decode($raw,true); if(!is_array($b)) fail('JSON không hợp lệ.');
 }
 if(in_array($action,['register','login'],true)){
 $name=strtolower(textField($b,'username',32));$pass=$b['password']??'';
 if(!preg_match('/^[a-z0-9_]{3,32}$/D',$name)||!is_string($pass)||strlen($pass)<8||strlen($pass)>72) fail('Tên đăng nhập 3–32 ký tự; mật khẩu 8–72 byte.');
 limitLogin($db,($_SERVER['REMOTE_ADDR']??'').':'.$action);
 if($action==='register'){
 $invite=$b['invite']??''; if(!is_string($invite)||strlen($c['invite_code'])<16||str_starts_with($c['invite_code'],'CHANGE_')||!hash_equals($c['invite_code'],$invite)) fail('Mã tham gia không đúng.',403);
 $display=textField($b,'display_name',80);if($display==='')$display=$name;
 try {query($db,'INSERT INTO users(username,display_name,password_hash,friend_code) VALUES(?,?,?,?)',[$name,$display,password_hash($pass,PASSWORD_DEFAULT),strtoupper(bin2hex(random_bytes(8)))]);}catch(PDOException $e){if($e->getCode()==='23000')fail('Tên đăng nhập đã tồn tại.',409);throw $e;}
 }
 $u=query($db,'SELECT * FROM users WHERE username=?',[$name])->fetch();
 if(!$u||!password_verify($pass,$u['password_hash'])) fail('Sai thông tin đăng nhập.',401);
 $token=bin2hex(random_bytes(32));query($db,'INSERT INTO sessions(token_hash,user_id) VALUES(?,?)',[hash('sha256',$token),$u['id']]);
 reply(['ok'=>true,'token'=>$token,'name'=>$u['display_name'],'code'=>$u['friend_code']]);
 }
 $auth=$_SERVER['HTTP_AUTHORIZATION']??$_SERVER['REDIRECT_HTTP_AUTHORIZATION']??'';
 if(!preg_match('/^Bearer ([a-f0-9]{64})$/D',$auth,$m))fail('Cần đăng nhập.',401);
 $hash=hash('sha256',$m[1]);$u=query($db,'SELECT u.id,u.display_name,u.friend_code FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.token_hash=?',[$hash])->fetch();
 if(!$u)fail('Phiên đăng nhập không hợp lệ.',401);$uid=(int)$u['id'];
 switch($action){
 case 'me':reply(['ok'=>true,'name'=>$u['display_name'],'code'=>$u['friend_code']]);
 case 'logout':query($db,'DELETE FROM sessions WHERE token_hash=?',[$hash]);reply(['ok'=>true]);
 case 'device':
 $t=textField($b,'push_token',512);query($db,'UPDATE sessions SET push_token=? WHERE token_hash=?',[$t?:null,$hash]);reply(['ok'=>true]);
 case 'friends':
 $list=query($db,'SELECT u.id,u.display_name AS name FROM friendships f JOIN users u ON u.id=IF(f.a=?,f.b,f.a) WHERE f.a=? OR f.b=? ORDER BY u.display_name',[$uid,$uid,$uid])->fetchAll();reply(['ok'=>true,'friends'=>$list]);
 case 'add_friend':
 $code=strtoupper(textField($b,'code',16));$other=(int)query($db,'SELECT id FROM users WHERE friend_code=?',[$code])->fetchColumn();
 if(!$other||$other===$uid)fail('Mã bạn bè không hợp lệ.');
 query($db,'INSERT IGNORE INTO friendships(a,b) VALUES(?,?)',[min($uid,$other),max($uid,$other)]);reply(['ok'=>true]);
 case 'send':
 $encoded=$b['image']??null;if(!is_string($encoded))fail('Thiếu ảnh.');
 $bytes=base64_decode($encoded,true);if($bytes===false||strlen($bytes)>3000000)fail('Ảnh quá lớn hoặc không hợp lệ.');
 $info=@getimagesizefromstring($bytes);if(!$info||$info[2]!==IMAGETYPE_JPEG||$info[0]>2048||$info[1]>2048)fail('Ảnh JPEG không hợp lệ.');
 $ids=$b['recipients']??null;if(!is_array($ids)||!count($ids)||count($ids)>20)fail('Chọn từ 1 đến 20 người nhận.');
 $ids=array_values(array_unique(array_map('intval',$ids)));
 foreach($ids as $id){if($id===$uid||!query($db,'SELECT 1 FROM friendships WHERE a=? AND b=?',[min($uid,$id),max($uid,$id)])->fetchColumn())fail('Người nhận không hợp lệ.',403);}
 $caption=textField($b,'caption',200);
 $drive=driveUpload($c,$bytes);
 try{$db->beginTransaction();query($db,'INSERT INTO photos(sender,drive_id,caption) VALUES(?,?,?)',[$uid,$drive,$caption]);$photo=(int)$db->lastInsertId();foreach($ids as $id)query($db,'INSERT INTO recipients(photo_id,user_id) VALUES(?,?)',[$photo,$id]);$db->commit();}
 catch(Throwable $e){if($db->inTransaction())$db->rollBack();driveDelete($c,$drive);throw $e;}
 notify($c,$db,$ids);reply(['ok'=>true,'id'=>$photo]);
 case 'latest':
 $p=query($db,'SELECT p.id,p.caption,p.created_at,u.display_name AS sender FROM recipients r JOIN photos p ON p.id=r.photo_id JOIN users u ON u.id=p.sender WHERE r.user_id=? ORDER BY p.id DESC LIMIT 1',[$uid])->fetch();reply(['ok'=>true,'photo'=>$p?:null]);
 case 'history':
 $before=max(0,(int)($_GET['before']??0));$limit=$before?' AND p.id<?':'';
 $args=[$uid,$uid];if($before)$args[]=$before;
 $p=query($db,'SELECT p.id,p.caption,p.created_at,u.display_name AS sender FROM photos p JOIN users u ON u.id=p.sender WHERE (p.sender=? OR EXISTS(SELECT 1 FROM recipients r WHERE r.photo_id=p.id AND r.user_id=?))'.$limit.' ORDER BY p.id DESC LIMIT 30',$args)->fetchAll();reply(['ok'=>true,'photos'=>$p]);
 case 'image':
 $id=(int)($_GET['id']??0);$drive=query($db,'SELECT p.drive_id FROM photos p WHERE p.id=? AND (p.sender=? OR EXISTS(SELECT 1 FROM recipients r WHERE r.photo_id=p.id AND r.user_id=?))',[$id,$uid,$uid])->fetchColumn();
 if(!$drive)fail('Không tìm thấy ảnh.',404);
 [$status,$bytes]=http('https://www.googleapis.com/drive/v3/files/'.rawurlencode($drive).'?alt=media',['Authorization: Bearer '.googleToken($c)]);
 if($status!==200)fail('Không tải được ảnh.',502);
 header('Content-Type: image/jpeg');echo $bytes;exit;
 default:fail('Không tìm thấy chức năng.',404);
 }
} catch(Throwable $e){error_log('Hung Locket: '.get_class($e).' '.$e->getCode());fail('Lỗi máy chủ. Kiểm tra cấu hình hoặc thử lại.',500);}
