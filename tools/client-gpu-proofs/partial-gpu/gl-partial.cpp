#define GL_GLEXT_PROTOTYPES 1
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GL/glcorearb.h>
#include <fstream>
#include <iostream>
#include <vector>
#include <string>
#include <stdexcept>
#include <cstring>
static void ck(bool b,const char*s){if(!b)throw std::runtime_error(s);}
static std::string read(const std::string&p){std::ifstream f(p,std::ios::binary);ck(bool(f),"read input");return {std::istreambuf_iterator<char>(f),{}};}
static GLuint shader(GLenum type,const std::string&s){GLuint sh=glCreateShader(type);const char* q=s.c_str();glShaderSource(sh,1,&q,nullptr);glCompileShader(sh);GLint ok;glGetShaderiv(sh,GL_COMPILE_STATUS,&ok);if(!ok){char log[8192];glGetShaderInfoLog(sh,8192,nullptr,log);throw std::runtime_error(log);}return sh;}
static GLuint program(const std::string &v,const std::string &f){auto vs=shader(GL_VERTEX_SHADER,v),fs=shader(GL_FRAGMENT_SHADER,f);GLuint p=glCreateProgram();glAttachShader(p,vs);glAttachShader(p,fs);glLinkProgram(p);GLint ok;glGetProgramiv(p,GL_LINK_STATUS,&ok);if(!ok){char log[8192];glGetProgramInfoLog(p,8192,nullptr,log);throw std::runtime_error(log);}return p;}
static void block(GLuint p,const char *name,int idx,const std::vector<float>&v){GLuint b=glGetUniformBlockIndex(p,name);if(b==GL_INVALID_INDEX)return;GLuint ub;glGenBuffers(1,&ub);glBindBuffer(GL_UNIFORM_BUFFER,ub);glBufferData(GL_UNIFORM_BUFFER,v.size()*sizeof(float),v.data(),GL_STATIC_DRAW);glUniformBlockBinding(p,b,idx);glBindBufferBase(GL_UNIFORM_BUFFER,idx,ub);}
static void write(const std::string &p,const void* x,size_t n){std::ofstream f(p,std::ios::binary);f.write((const char*)x,n);}
int main(int argc,char**argv){try{
ck(argc==2,"usage directory");std::string d=argv[1];auto get=(PFNEGLGETPLATFORMDISPLAYEXTPROC)eglGetProcAddress("eglGetPlatformDisplayEXT");ck(get!=nullptr,"getplatform");EGLDisplay display=get(EGL_PLATFORM_SURFACELESS_MESA,EGL_DEFAULT_DISPLAY,nullptr);ck(display!=EGL_NO_DISPLAY,"display");EGLint a,b;ck(eglInitialize(display,&a,&b),"eglinit");ck(eglBindAPI(EGL_OPENGL_API),"bind gl");EGLint cfgAttrib[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_BIT,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE};EGLConfig cfg;EGLint count;ck(eglChooseConfig(display,cfgAttrib,&cfg,1,&count)&&count,"config");EGLint ctxAttrib[]={EGL_CONTEXT_MAJOR_VERSION_KHR,3,EGL_CONTEXT_MINOR_VERSION_KHR,3,EGL_CONTEXT_OPENGL_PROFILE_MASK_KHR,EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT_KHR,EGL_NONE};auto ctx=eglCreateContext(display,cfg,EGL_NO_CONTEXT,ctxAttrib);ck(ctx!=EGL_NO_CONTEXT,"context");EGLint surfaceAttrib[]={EGL_WIDTH,160,EGL_HEIGHT,128,EGL_NONE};auto surface=eglCreatePbufferSurface(display,cfg,surfaceAttrib);ck(surface!=EGL_NO_SURFACE,"surface");ck(eglMakeCurrent(display,surface,surface,ctx),"makecurrent");std::cout<<"Renderer: "<<glGetString(GL_RENDERER)<<"\nGL: "<<glGetString(GL_VERSION)<<"\n";

const int W=64,H=64;GLuint p=program(read(d+"/ray.vert"),read(d+"/ray.frag"));
GLuint fbo,out;glGenFramebuffers(1,&fbo);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glGenTextures(1,&out);glBindTexture(GL_TEXTURE_2D,out);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,W,H,0,GL_RGBA,GL_FLOAT,nullptr);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,out,0);ck(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"fbo");
GLuint tex[2];glGenTextures(2,tex);
for(int i=0;i<2;i++){glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,tex[i]);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);}
auto rays=read(d+"/rays.rgba32f");ck(rays.size()==4096*8*4,"ray file extent");glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,2,4096,0,GL_RGBA,GL_FLOAT,rays.data());
glUseProgram(p);glUniform1i(glGetUniformLocation(p,"Sampler0"),0);glUniform1i(glGetUniformLocation(p,"Rays"),1);
GLuint vao;glGenVertexArrays(1,&vao);glBindVertexArray(vao);glViewport(0,0,W,H);glDisable(GL_BLEND);glDisable(GL_DITHER);glDisable(GL_DEPTH_TEST);
for(std::string name:{"before","after"}){
 auto src=read(d+"/map-"+name+".rgba");ck(src.size()==128*128*4,"map extent");glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,tex[0]);if(name=="before")glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,128,128,0,GL_RGBA,GL_UNSIGNED_BYTE,src.data());else {auto old=read(d+"/map-before.rgba");int changed=-1;for(int i=0;i<16384;i++)if(memcmp(src.data()+i*4,old.data()+i*4,4)){ck(changed<0,"one texel change");changed=i;}ck(changed>=0,"one edit");glTexSubImage2D(GL_TEXTURE_2D,0,changed%128,changed/128,1,1,GL_RGBA,GL_UNSIGNED_BYTE,src.data()+changed*4);}
 glDrawArrays(GL_TRIANGLES,0,3);glFinish();std::vector<float> hits(W*H*4);glReadPixels(0,0,W,H,GL_RGBA,GL_FLOAT,hits.data());write(d+"/gpu-"+name+".f32",hits.data(),hits.size()*4);ck(glGetError()==GL_NO_ERROR,"GL error");
}
eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);eglDestroySurface(display,surface);eglDestroyContext(display,ctx);eglTerminate(display);std::cout<<" Two actual raw-map partial geometry draws; 4096 rays each, one changed stock map texel between. Isolated GPU fixture, not a Minecraft game frame.\n";
}catch(std::exception&e){std::cerr<<e.what()<<"\n";return 1;}}
