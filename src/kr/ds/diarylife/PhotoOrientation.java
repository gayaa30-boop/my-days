package kr.ds.diarylife;
import android.graphics.*;
import android.media.ExifInterface;
import java.io.File;
final class PhotoOrientation {
 static Bitmap decode(File f,int maxSize){
  BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getPath(),o);
  o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>maxSize*2)o.inSampleSize*=2;
  o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeFile(f.getPath(),o);if(b==null)return null;
  int orientation=1;try{orientation=new ExifInterface(f.getAbsolutePath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);}catch(Exception ignored){}
  Matrix m=new Matrix();switch(orientation){
   case 2:m.setScale(-1,1);break;case 3:m.setRotate(180);break;case 4:m.setScale(1,-1);break;
   case 5:m.setRotate(90);m.postScale(-1,1);break;case 6:m.setRotate(90);break;
   case 7:m.setRotate(-90);m.postScale(-1,1);break;case 8:m.setRotate(-90);break;default:return b;
  }
  Bitmap rotated=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);if(rotated!=b)b.recycle();return rotated;
 }
}
