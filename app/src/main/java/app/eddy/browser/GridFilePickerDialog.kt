package app.eddy.browser
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.core.content.ContextCompat
import java.io.File
@Composable
fun GridFilePickerDialog(onSelect:(Array<Uri>)->Unit,onSystem:()->Unit,onDismiss:()->Unit){
val ctx=LocalContext.current
val prefs=remember{ctx.getSharedPreferences("eddy_picker",Context.MODE_PRIVATE)}
var cols by remember{mutableIntStateOf(prefs.getInt("cols",5).coerceIn(5,10))}
val root=remember{Environment.getExternalStorageDirectory()}
var dir by remember{mutableStateOf(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).takeIf{it.exists()}?:root)}
val sel=remember{mutableStateListOf<File>()}
var rev by remember{mutableIntStateOf(0)}
val perm=if(Build.VERSION.SDK_INT>=33)Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
fun chk(c:Context,p:String)=if(Build.VERSION.SDK_INT>=30)Environment.isExternalStorageManager()else ContextCompat.checkSelfPermission(c,p)==PackageManager.PERMISSION_GRANTED
val lo=LocalLifecycleOwner.current
var ok by remember{mutableStateOf(chk(ctx,perm))}
DisposableEffect(lo){val o=LifecycleEventObserver{_,e->if(e==Lifecycle.Event.ON_RESUME){ok=chk(ctx,perm);rev++}};lo.lifecycle.addObserver(o);onDispose{lo.lifecycle.removeObserver(o)}}
val lp=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok=it;rev++}
LaunchedEffect(Unit){if(!ok)lp.launch(perm)}
val items=remember(dir,rev,ok){(dir.listFiles()?.toList()?:emptyList()).sortedWith(compareBy({!it.isDirectory},{-it.lastModified()}))}
Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)){
Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface){
Column(Modifier.fillMaxSize().padding(10.dp)){
Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
Text("Adjuntar (${sel.size})",style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
if(!ok&&Build.VERSION.SDK_INT>=30)TextButton(onClick={ctx.startActivity(android.content.Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+ctx.packageName)))}){Text("Permiso")};TextButton(onClick=onSystem){Text("Sistema")}
Button(enabled=sel.isNotEmpty(),onClick={onSelect(sel.map{Uri.fromFile(it)}.toTypedArray())}){Text("OK")}
IconButton(onClick=onDismiss){Icon(Icons.Default.Close,"Cerrar")}
}
Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
listOf(5,6,7,8,9,10).forEach{n->FilterChip(selected=cols==n,onClick={cols=n;prefs.edit().putInt("cols",n).apply()},label={Text("${n}c")})}
}
Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
IconButton(enabled=dir.parentFile!=null&&dir!=root,onClick={dir.parentFile?.let{dir=it}}){Icon(Icons.Default.ArrowUpward,"Subir")}
AssistChip(onClick={dir=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)},label={Text("Descargas")})
AssistChip(onClick={dir=root},label={Text("Raiz")})
Text(dir.name,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelMedium)
}
LazyVerticalGrid(columns=GridCells.Fixed(cols),modifier=Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
items(items,key={it.absolutePath}){f->
val chk=sel.contains(f)
val pad=if(cols>=8)2.dp else 4.dp
Column(Modifier.clip(RoundedCornerShape(8.dp)).background(if(chk)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha=0.4f)).clickable{if(f.isDirectory)dir=f else if(chk)sel.remove(f) else sel.add(f)}.padding(pad),horizontalAlignment=Alignment.CenterHorizontally){
Box(Modifier.fillMaxWidth().aspectRatio(1f)){
Icon(if(f.isDirectory)Icons.Default.Folder else Icons.Default.InsertDriveFile,null,modifier=Modifier.fillMaxSize(0.56f).align(Alignment.Center),tint=if(f.isDirectory)Color(0xFFE6A100) else MaterialTheme.colorScheme.primary)
if(!f.isDirectory){
val bsz=if(cols>=8)14.dp else 18.dp
Box(Modifier.align(Alignment.TopEnd).size(bsz).clip(RoundedCornerShape(3.dp)).background(if(chk)MaterialTheme.colorScheme.primary else Color.Black.copy(alpha=0.35f)).border(1.dp,Color.White,RoundedCornerShape(3.dp))){
if(chk)Icon(Icons.Default.Check,null,tint=Color.White,modifier=Modifier.fillMaxSize())
}
}
}
Text(f.name,maxLines=2,overflow=TextOverflow.Ellipsis,fontSize=if(cols>=8)9.sp else 11.sp,lineHeight=if(cols>=8)10.sp else 12.sp,textAlign=TextAlign.Center)
}
}
}
}
}
}
}
