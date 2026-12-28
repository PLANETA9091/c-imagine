#define GL_GLEXT_PROTOTYPES
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GL/glcorearb.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#define W 1280
#define H 720
static void fail(const char *msg){fprintf(stderr,"%s\n",msg);exit(1);}
static char *load(const char *p,size_t n){FILE *f=fopen(p,"rb");if(!f)fail(p);fseek(f,0,SEEK_END);long l=ftell(f);rewind(f);if(n&&l!=n)fail("bad length");char*s=calloc(l+1,1);if(fread(s,1,l,f)!=l)fail("read");fclose(f);return s;}
static GLuint shader(GLenum kind,const char *src){GLuint o=glCreateShader(kind);glShaderSource(o,1,&src,NULL);glCompileShader(o);GLint ok;glGetShaderiv(o,GL_COMPILE_STATUS,&ok);if(!ok){char buf[8192];glGetShaderInfoLog(o,8192,NULL,buf);fail(buf);}return o;}
static GLuint tex(int unit,int w,int h,const void *data){GLuint o;glGenTextures(1,&o);glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,o);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,data);return o;}
int main(int argc,char **argv){
 if(argc!=2)fail("version");char path[128];
 EGLDisplay d=eglGetPlatformDisplay(EGL_PLATFORM_SURFACELESS_MESA,EGL_DEFAULT_DISPLAY,NULL);if(!eglInitialize(d,NULL,NULL))fail("init");eglBindAPI(EGL_OPENGL_API);
 EGLint attrs[]={EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE};EGLConfig cfg;EGLint count;if(!eglChooseConfig(d,attrs,&cfg,1,&count)||!count)fail("config");EGLint ca[]={EGL_CONTEXT_MAJOR_VERSION,3,EGL_CONTEXT_MINOR_VERSION,3,EGL_NONE};EGLContext c=eglCreateContext(d,cfg,EGL_NO_CONTEXT,ca);EGLint pa[]={EGL_WIDTH,W,EGL_HEIGHT,H,EGL_NONE};EGLSurface s=eglCreatePbufferSurface(d,cfg,pa);if(!eglMakeCurrent(d,s,s,c))fail("context");
 printf("GL renderer: %s\n",glGetString(GL_RENDERER));sprintf(path,"%s.fsh",argv[1]);char *fs=load(path,0);
 const char *vs="#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(location=0) out vec2 texCoord;void main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);texCoord=p;gl_Position=vec4(p*2.-1.,0.,1.);}";
 GLuint pr=glCreateProgram();glAttachShader(pr,shader(GL_VERTEX_SHADER,vs));glAttachShader(pr,shader(GL_FRAGMENT_SHADER,fs));glLinkProgram(pr);GLint ok;glGetProgramiv(pr,GL_LINK_STATUS,&ok);if(!ok){char buf[8192];glGetProgramInfoLog(pr,8192,NULL,buf);fail(buf);}glUseProgram(pr);
 unsigned char *raw=malloc(W*H*4);for(int i=0;i<W*H;i++){raw[i*4]=180;raw[i*4+1]=160;raw[i*4+2]=230;raw[i*4+3]=255;}
 tex(0,W,H,raw);sprintf(path,"%s-0.raw",argv[1]);tex(1,1024,340,load(path,1024*340*4));sprintf(path,"%s-1.raw",argv[1]);tex(2,2048,528,load(path,2048*528*4));
 const char*names[]={"RawSampler","GeometrySampler","ResourceSampler"};for(int i=0;i<3;i++)glUniform1i(glGetUniformLocation(pr,names[i]),i);
 float si[]={W,H,W,H,1024,340,2048,528};GLuint ubo[2];glGenBuffers(2,ubo);glBindBuffer(GL_UNIFORM_BUFFER,ubo[0]);glBufferData(GL_UNIFORM_BUFFER,sizeof(si),si,GL_STATIC_DRAW);glUniformBlockBinding(pr,glGetUniformBlockIndex(pr,"SamplerInfo"),0);glBindBufferBase(GL_UNIFORM_BUFFER,0,ubo[0]);sprintf(path,"%s.uniform",argv[1]);glBindBuffer(GL_UNIFORM_BUFFER,ubo[1]);glBufferData(GL_UNIFORM_BUFFER,32,load(path,32),GL_STATIC_DRAW);glUniformBlockBinding(pr,glGetUniformBlockIndex(pr,"SurfaceConfig"),1);glBindBufferBase(GL_UNIFORM_BUFFER,1,ubo[1]);
 GLuint vao;glGenVertexArrays(1,&vao);glBindVertexArray(vao);glViewport(0,0,W,H);glDrawArrays(GL_TRIANGLES,0,3);glFinish();glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,raw);sprintf(path,"%s-output.raw",argv[1]);FILE *f=fopen(path,"wb");fwrite(raw,1,W*H*4,f);fclose(f);printf("gl error %u\n",glGetError());eglTerminate(d);
}
