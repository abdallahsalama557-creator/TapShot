package app.tapshot;

import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.provider.MediaStore;
import org.json.JSONArray;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class Captures {
    static JSONArray list(SharedPreferences p){
        try{return new JSONArray(p.getString("captures","[]"));}catch(Exception e){return new JSONArray();}
    }
    static synchronized Uri save(Context c,Bitmap bitmap) throws Exception {
        String stamp=new SimpleDateFormat("yyyyMMdd_HHmmss_SSS",Locale.US).format(new Date());
        ContentValues v=new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME,"TapShot_"+stamp+".png");
        v.put(MediaStore.Images.Media.MIME_TYPE,"image/png");
        v.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/TapShot");
        v.put(MediaStore.Images.Media.IS_PENDING,1);
        ContentResolver r=c.getContentResolver();
        Uri u=r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
        if(u==null)throw new IllegalStateException("Cannot create image");
        try{
            try(OutputStream out=r.openOutputStream(u)){
                if(out==null||!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw new IllegalStateException("Cannot write image");
            }
            v.clear();v.put(MediaStore.Images.Media.IS_PENDING,0);r.update(u,v,null,null);
            SharedPreferences p=c.getSharedPreferences("tapshot",Context.MODE_PRIVATE);
            JSONArray old=list(p),next=new JSONArray();next.put(u.toString());
            for(int i=0;i<old.length()&&i<99;i++)next.put(old.optString(i));
            p.edit().putString("captures",next.toString()).apply();
            return u;
        }catch(Exception e){r.delete(u,null,null);throw e;}
    }
}
