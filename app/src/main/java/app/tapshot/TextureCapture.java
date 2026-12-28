package app.tapshot;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.Handler;
import android.util.Log;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** GPU-backed screen consumer. All methods run on the frame handler's thread. */
final class TextureCapture implements AutoCloseable {
    private static final String TAG="TapShotTexture";
    private static final int EXTERNAL=GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
    private static final String VERTEX=
        "attribute vec2 aPosition; attribute vec2 aUv; uniform mat4 uTransform; varying vec2 vUv;" +
        "void main(){ gl_Position=vec4(aPosition,0.0,1.0); vUv=(uTransform*vec4(aUv,0.0,1.0)).xy; }";
    private static final String FRAGMENT=
        "#extension GL_OES_EGL_image_external : require\n" +
        "precision mediump float; uniform samplerExternalOES uTexture; varying vec2 vUv;" +
        "void main(){ gl_FragColor=texture2D(uTexture,vUv); }";
    private EGLDisplay egl=EGL14.EGL_NO_DISPLAY;
    private EGLContext context=EGL14.EGL_NO_CONTEXT;
    private EGLSurface base=EGL14.EGL_NO_SURFACE;
    private EGLConfig config;
    private SurfaceTexture stream;
    private Surface surface;
    private int texture,program,positionLoc,uvLoc,transformLoc,samplerLoc;
    private boolean hasFrame,closed;
    private int width,height;
    private final float[] transform=new float[16];
    private final FloatBuffer vertices=ByteBuffer.allocateDirect(16*4).order(ByteOrder.nativeOrder()).asFloatBuffer();

    TextureCapture(int w,int h,Handler handler,Runnable onFrame) {
        try {
            vertices.put(new float[]{-1,-1,0,0, 1,-1,1,0, -1,1,0,1, 1,1,1,1}).position(0);
            egl=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version=new int[2];
            require(egl!=EGL14.EGL_NO_DISPLAY&&EGL14.eglInitialize(egl,version,0,version,1),"EGL display");
            int[] attrs={EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE};
            EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];
            require(EGL14.eglChooseConfig(egl,attrs,0,configs,0,1,count,0)&&count[0]>0,"EGL config");
            config=configs[0];
            context=EGL14.eglCreateContext(egl,config,EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
            require(context!=EGL14.EGL_NO_CONTEXT,"EGL context");
            base=pbuffer(1,1);makeCurrent(base);
            int[] ids=new int[1];GLES20.glGenTextures(1,ids,0);texture=ids[0];
            require(texture!=0,"GL texture");
            GLES20.glBindTexture(EXTERNAL,texture);
            GLES20.glTexParameteri(EXTERNAL,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(EXTERNAL,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(EXTERNAL,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(EXTERNAL,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            program=link(VERTEX,FRAGMENT);
            positionLoc=GLES20.glGetAttribLocation(program,"aPosition");
            uvLoc=GLES20.glGetAttribLocation(program,"aUv");
            transformLoc=GLES20.glGetUniformLocation(program,"uTransform");
            samplerLoc=GLES20.glGetUniformLocation(program,"uTexture");
            require(positionLoc>=0&&uvLoc>=0&&transformLoc>=0&&samplerLoc>=0,"GL locations");
            width=w;height=h;
            stream=new SurfaceTexture(texture);stream.setDefaultBufferSize(w,h);
            surface=new Surface(stream);
            stream.setOnFrameAvailableListener(s->{
                if(closed)return;
                try {
                    s.updateTexImage();s.getTransformMatrix(transform);hasFrame=true;
                    onFrame.run();
                }catch(RuntimeException e){Log.w(TAG,"Could not update screen texture",e);}
            },handler);
        }catch(RuntimeException|OutOfMemoryError e){close();throw e;}
    }
    Surface surface(){return surface;}
    boolean hasFrame(){return hasFrame;}
    void resize(int w,int h){
        width=w;height=h;hasFrame=false;stream.setDefaultBufferSize(w,h);
    }
    Bitmap snapshot(){
        require(hasFrame&&!closed,"No texture frame");
        EGLSurface target=pbuffer(width,height);
        try{
            makeCurrent(target);
            GLES20.glViewport(0,0,width,height);
            GLES20.glUseProgram(program);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(EXTERNAL,texture);
            GLES20.glUniform1i(samplerLoc,0);
            GLES20.glUniformMatrix4fv(transformLoc,1,false,transform,0);
            vertices.position(0);GLES20.glVertexAttribPointer(positionLoc,2,GLES20.GL_FLOAT,false,16,vertices);
            vertices.position(2);GLES20.glVertexAttribPointer(uvLoc,2,GLES20.GL_FLOAT,false,16,vertices);
            GLES20.glEnableVertexAttribArray(positionLoc);GLES20.glEnableVertexAttribArray(uvLoc);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
            int stride=width*4;
            ByteBuffer raw=ByteBuffer.allocateDirect(stride*height).order(ByteOrder.nativeOrder());
            GLES20.glReadPixels(0,0,width,height,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,raw);
            require(GLES20.glGetError()==GLES20.GL_NO_ERROR,"GL readback");
            byte[] top=new byte[stride],bottom=new byte[stride];
            for(int y=0;y<height/2;y++){
                int a=y*stride,b=(height-1-y)*stride;
                raw.position(a);raw.get(top);raw.position(b);raw.get(bottom);
                raw.position(a);raw.put(bottom);raw.position(b);raw.put(top);
            }
            Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
            raw.position(0);bitmap.copyPixelsFromBuffer(raw);
            return bitmap;
        }finally{
            makeCurrent(base);EGL14.eglDestroySurface(egl,target);
        }
    }
    private EGLSurface pbuffer(int w,int h){
        EGLSurface result=EGL14.eglCreatePbufferSurface(egl,config,
            new int[]{EGL14.EGL_WIDTH,w,EGL14.EGL_HEIGHT,h,EGL14.EGL_NONE},0);
        require(result!=EGL14.EGL_NO_SURFACE,"EGL pbuffer");return result;
    }
    private void makeCurrent(EGLSurface s){
        require(EGL14.eglMakeCurrent(egl,s,s,context),"EGL make current");
    }
    private static void require(boolean ok,String what){
        if(!ok)throw new IllegalStateException(what);
    }
    private static int shader(int type,String source){
        int s=GLES20.glCreateShader(type);
        require(s!=0,"GL shader");
        GLES20.glShaderSource(s,source);GLES20.glCompileShader(s);
        int[] status=new int[1];GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,status,0);
        if(status[0]==0){String log=GLES20.glGetShaderInfoLog(s);GLES20.glDeleteShader(s);throw new IllegalStateException(log);}
        return s;
    }
    private static int link(String vertex,String fragment){
        int v=shader(GLES20.GL_VERTEX_SHADER,vertex),f=0,p=0;
        try{
            f=shader(GLES20.GL_FRAGMENT_SHADER,fragment);p=GLES20.glCreateProgram();
            require(p!=0,"GL program");
            GLES20.glAttachShader(p,v);GLES20.glAttachShader(p,f);GLES20.glLinkProgram(p);
            int[] status=new int[1];GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,status,0);
            if(status[0]==0)throw new IllegalStateException(GLES20.glGetProgramInfoLog(p));
            return p;
        }catch(RuntimeException e){if(p!=0)GLES20.glDeleteProgram(p);throw e;}
        finally{GLES20.glDeleteShader(v);if(f!=0)GLES20.glDeleteShader(f);}
    }
    @Override public void close(){
        if(closed)return;closed=true;
        if(stream!=null){stream.setOnFrameAvailableListener(null);stream.release();stream=null;}
        if(surface!=null){surface.release();surface=null;}
        if(egl!=EGL14.EGL_NO_DISPLAY){
            if(context!=EGL14.EGL_NO_CONTEXT&&base!=EGL14.EGL_NO_SURFACE){
                if(EGL14.eglMakeCurrent(egl,base,base,context)){
                    if(program!=0)GLES20.glDeleteProgram(program);
                    if(texture!=0)GLES20.glDeleteTextures(1,new int[]{texture},0);
                }
            }
            EGL14.eglMakeCurrent(egl,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);
            if(base!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(egl,base);
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(egl,context);
            EGL14.eglTerminate(egl);EGL14.eglReleaseThread();
        }
        egl=EGL14.EGL_NO_DISPLAY;context=EGL14.EGL_NO_CONTEXT;base=EGL14.EGL_NO_SURFACE;
    }
}
