package com.criapix.fm1droid.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.criapix.fm1droid.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private val ink=Color(0xFFB8DBA3)
private val surface=Color(0xFF202824)

/** Displays the unmodified firmware LCD from the known 1280x820 native panel. */
@Composable fun FirmwareLcd(modifier: Modifier, fps:Int, previewId:String?) {
  val bitmap=remember { Bitmap.createBitmap(1280,820,Bitmap.Config.ARGB_8888) }
  val img=remember(bitmap){bitmap.asImageBitmap()}
  val buf=remember { ByteBuffer.allocateDirect(1280*820*4) }
  var frame by remember { mutableIntStateOf(0) }
  val context=LocalContext.current
  LaunchedEffect(buf,fps){
    Native.setLayout(1280)
    var last=0L
    while(true){
      val now=withFrameNanos{it}
      if(!DisplayRate.ready(last,now,fps)) continue
      last=now
      if(Native.draw(buf)){buf.rewind();bitmap.copyPixelsFromBuffer(buf);buf.rewind();frame++}
    }
  }
  LaunchedEffect(previewId){
    val id=previewId ?: return@LaunchedEffect
    delay(2400)
    if(frame==0) return@LaunchedEffect
    val crop=Bitmap.createBitmap(bitmap,370,42,480,480)
    try { withContext(Dispatchers.IO){
      val dir=File(context.filesDir,"previews").apply{mkdirs()}; val tmp=File(dir,"$id.tmp")
      tmp.outputStream().use{crop.compress(Bitmap.CompressFormat.PNG,100,it)}
      java.nio.file.Files.move(tmp.toPath(),File(dir,"$id.png").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    } } catch (e:kotlinx.coroutines.CancellationException){throw e} catch(e:Exception){} finally {crop.recycle()}
  }
  Canvas(modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black)) {
    frame
    val side=minOf(size.width,size.height).roundToInt().coerceAtLeast(1)
    drawImage(img,srcOffset=IntOffset(370,42),srcSize=IntSize(480,480),dstOffset=IntOffset(((size.width-side)/2).roundToInt(),((size.height-side)/2).roundToInt()),dstSize=IntSize(side,side),filterQuality=FilterQuality.None)
  }
}

@Composable fun InstrumentScreen(emu:Emu,pad:Gamepad,modifier:Modifier=Modifier,lcdOnly:Boolean=false){
  val state by emu.state.collectAsState()
  val ready=state.current!=null && !state.booting && !state.halted
  val preview=state.current?.id?.takeUnless{state.booting}
  val play=pad.keyboard
  val active=pad.activeMap
  BoxWithConstraints(modifier.fillMaxSize().background(Color(0xFF111714)).padding(4.dp)){
    val portrait=maxHeight>maxWidth
    if(lcdOnly){FirmwareLcd(Modifier.fillMaxSize(),state.displayFps,preview);return@BoxWithConstraints}
    if(portrait){
      Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)){
        FirmwareLcd(Modifier.weight(1f).fillMaxWidth(),state.displayFps,preview)
        EncoderRow(pad,3..6,ready,Modifier.fillMaxWidth())
        EncoderRow(pad,0..2,ready,Modifier.fillMaxWidth(),emu)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
          KeyTile(0,"OCT−",pad.labelFor(100),ready,Modifier.weight(1f).height(32.dp));KeyTile(1,"OCT+",pad.labelFor(101),ready,Modifier.weight(1f).height(32.dp))
          Text("L1 ${Gamepad.ACTIONS[active[android.view.KeyEvent.KEYCODE_BUTTON_L1] ?: -1]} · R1 ${Gamepad.ACTIONS[active[android.view.KeyEvent.KEYCODE_BUTTON_R1] ?: -1]}",Modifier.weight(2f),color=ink,fontSize=10.sp,maxLines=2)
        }
        FunctionGrid(pad,ready,Modifier.fillMaxWidth())
        PadRow(pad,ready,Modifier.fillMaxWidth())
      }
    }else{
      Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
          Column(Modifier.weight(.88f).fillMaxHeight(),verticalArrangement=Arrangement.SpaceEvenly){
            EncoderRow(pad,0..1,ready,Modifier.fillMaxWidth())
            EncoderRow(pad,2..2,ready,Modifier.fillMaxWidth(),emu)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
              KeyTile(0,"OCT−",pad.labelFor(100),ready,Modifier.weight(1f).height(32.dp));KeyTile(1,"OCT+",pad.labelFor(101),ready,Modifier.weight(1f).height(32.dp))
            }
            Text("L1 ${Gamepad.ACTIONS[active[android.view.KeyEvent.KEYCODE_BUTTON_L1] ?: -1] ?: "Aus"} · R1 ${Gamepad.ACTIONS[active[android.view.KeyEvent.KEYCODE_BUTTON_R1] ?: -1] ?: "Aus"}",color=ink,fontSize=10.sp,maxLines=2)
          }
          FirmwareLcd(Modifier.weight(1.35f).fillMaxHeight(),state.displayFps,preview)
          Column(Modifier.weight(1.15f).fillMaxHeight(),verticalArrangement=Arrangement.SpaceEvenly){
            EncoderRow(pad,3..4,ready,Modifier.fillMaxWidth())
            EncoderRow(pad,5..6,ready,Modifier.fillMaxWidth())
            FunctionGrid(pad,ready,Modifier.fillMaxWidth())
          }
        }
        PadRow(pad,ready,Modifier.fillMaxWidth())
      }
    }
  }
}
@Composable private fun EncoderRow(pad:Gamepad,range:IntRange,ready:Boolean,modifier:Modifier,emu:Emu?=null){
  Row(modifier,horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.CenterVertically){
    if(emu!=null) MasterKnob(emu,ready,Modifier.weight(1f))
    range.forEach { id -> Encoder(id,Gamepad.ENCS[id],pad.axisLabel(id),ready,Modifier.weight(1f)) }
  }
}
@Composable private fun MasterKnob(emu:Emu,ready:Boolean,modifier:Modifier){
  var value by remember{mutableIntStateOf(emu.prefs.pot)}
  Column(modifier, horizontalAlignment=Alignment.CenterHorizontally){
    Text("MASTER",fontSize=9.sp,maxLines=1)
    Canvas(Modifier.size(26.dp).pointerInput(ready){if(ready)detectDragGestures{ch,d->ch.consume();value=(value+((d.x-d.y)*4).roundToInt()).coerceIn(0,1023);Native.pot(value);emu.savePot(value)}}){
      drawCircle(surface);drawCircle(ink,radius=size.minDimension*.38f,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()));val a=(value/1023f*4.7f+2.35f);drawLine(ink,center,center+Offset(kotlin.math.cos(a)*size.width*.35f,kotlin.math.sin(a)*size.height*.35f),2.dp.toPx())
    }
  }
}
@Composable private fun Encoder(id:Int,name:String,label:String,ready:Boolean,modifier:Modifier){
  var angle by remember{mutableIntStateOf(0)}
  Column(modifier,horizontalAlignment=Alignment.CenterHorizontally){
    Text(name,fontSize=9.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
    Canvas(Modifier.size(30.dp).pointerInput(id,ready){if(ready){var acc=0f;detectDragGestures{ch,d->ch.consume();acc+=(d.x-d.y)/8f;val n=acc.toInt();if(n!=0){acc-=n;angle+=n;Native.enc(id,n)}}}}){
      drawCircle(surface);drawCircle(ink,radius=size.minDimension*.41f,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()));val a=angle*.12f-1.57f;drawLine(ink,center,center+Offset(kotlin.math.cos(a)*size.width*.35f,kotlin.math.sin(a)*size.height*.35f),2.dp.toPx())
    }
    Text(label.ifBlank{"–"},fontSize=9.sp,color=ink,maxLines=1)
  }
}
@Composable private fun FunctionGrid(pad:Gamepad,ready:Boolean,modifier:Modifier){
  Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)){
    (0..1).forEach { row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(2.dp)){
      (0..5).forEach { col->val id=2+row*6+col;KeyTile(id,Gamepad.NAMES[id],pad.labelFor(id),ready,Modifier.weight(1f).height(31.dp))}
    }}
  }
}
@Composable private fun PadRow(pad:Gamepad,ready:Boolean,modifier:Modifier){
  val map=pad.activeMap
  val codes=if(pad.keyboard && map.values.count{it in 14..28}==10)Gamepad.NOTES.keys.toList() else Gamepad.BUTTONS.take(8)
  Row(modifier,horizontalArrangement=Arrangement.spacedBy(3.dp)){
    codes.forEachIndexed { i,code->
      val id=map[code] ?: -1
      val desc=if(id in 14..28) "Ton ${codes.take(i+1).count{(map[it] ?: -1) in 14..28}}" else Gamepad.ACTIONS[id] ?: "Aus"
      KeyTile(id,Gamepad.name(code),desc,ready,Modifier.weight(1f).height(42.dp),id in 14..28,externalPressed=code in pad.pressedCodes,onDown={pad.touchButton(code,true)},onUp={pad.touchButton(code,false)})
    }
  }
}
@Composable private fun KeyTile(id:Int,title:String,label:String,ready:Boolean,modifier:Modifier,note:Boolean=false,externalPressed:Boolean=false,onDown:(()->Unit)?=null,onUp:(()->Unit)?=null){
  var pressed by remember(id){mutableStateOf(false)}
  val active=pressed || externalPressed
  val shape=RoundedCornerShape(4.dp)
  Column(modifier.clip(shape).background(if(active)ink else if(note)Color(0xFF70514F) else surface).border(1.dp,Color(0xFF536057),shape).pointerInput(id,ready,title){
    if(ready)detectTapGestures(onPress={pressed=true;if(onDown!=null)onDown() else Native.key(id,true,100);try{tryAwaitRelease()}finally{if(onUp!=null)onUp() else Native.key(id,false,0);pressed=false}})
  },verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
    Text(title,color=if(active)Color.Black else Color.White,fontSize=if(note)16.sp else 9.sp,maxLines=1,overflow=TextOverflow.Clip)
    if(label.isNotBlank())Text(label,color=if(active)Color.Black else ink,fontSize=9.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
  }
}
