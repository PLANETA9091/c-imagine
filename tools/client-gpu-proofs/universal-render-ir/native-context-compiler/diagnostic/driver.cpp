#define GL_GLEXT_PROTOTYPES 1
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GL/glcorearb.h>
#include <iostream>
#include <fstream>
#include <vector>
#include <string>
#include <stdexcept>
#include <sstream>
#include <chrono>
#include <sys/resource.h>
static void ck(bool b,const char*s){if(!b)throw std::runtime_error(s);}
static std::string read(const std::string&p){std::ifstream f(p,std::ios::binary);ck(bool(f),"read input");return {std::istreambuf_iterator<char>(f),{}};}
static GLuint shader(GLenum type,const std::string&s){GLuint sh=glCreateShader(type);const char* q=s.c_str();glShaderSource(sh,1,&q,nullptr);glCompileShader(sh);GLint ok;glGetShaderiv(sh,GL_COMPILE_STATUS,&ok);if(!ok){char log[16384];glGetShaderInfoLog(sh,16384,nullptr,log);throw std::runtime_error(log);}return sh;}
static GLuint texture(int unit,int w,int h,GLenum internal,GLenum format,const void* ptr){
 GLuint tex;glGenTextures(1,&tex);glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,tex);
 glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
 glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
 glPixelStorei(GL_UNPACK_ALIGNMENT,1);glTexImage2D(GL_TEXTURE_2D,0,internal,w,h,0,format,GL_UNSIGNED_INT,ptr);ck(glGetError()==GL_NO_ERROR,"texture upload");return tex;
}
int main(int argc,char**argv){try{
 ck(argc==2,"usage fixture-directory");std::string d=argv[1];auto get=(PFNEGLGETPLATFORMDISPLAYEXTPROC)eglGetProcAddress("eglGetPlatformDisplayEXT");ck(get!=nullptr,"platform");
 EGLDisplay display=get(EGL_PLATFORM_SURFACELESS_MESA,EGL_DEFAULT_DISPLAY,nullptr);ck(display!=EGL_NO_DISPLAY,"display");
 EGLint a,b;ck(eglInitialize(display,&a,&b),"eglinit");ck(eglBindAPI(EGL_OPENGL_API),"bind gl");
 EGLint attrs[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_BIT,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE};
 EGLConfig cfg;EGLint count;ck(eglChooseConfig(display,attrs,&cfg,1,&count)&&count,"config");
 EGLint ctxattr[]={EGL_CONTEXT_MAJOR_VERSION_KHR,3,EGL_CONTEXT_MINOR_VERSION_KHR,3,EGL_CONTEXT_OPENGL_PROFILE_MASK_KHR,EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT_KHR,EGL_NONE};
 EGLContext ctx=eglCreateContext(display,cfg,EGL_NO_CONTEXT,ctxattr);ck(ctx!=EGL_NO_CONTEXT,"context");
 EGLint sattr[]={EGL_WIDTH,64,EGL_HEIGHT,64,EGL_NONE};auto surf=eglCreatePbufferSurface(display,cfg,sattr);ck(surf!=EGL_NO_SURFACE,"surface");ck(eglMakeCurrent(display,surf,surf,ctx),"makecurrent");
 std::string renderer(reinterpret_cast<const char*>(glGetString(GL_RENDERER)));std::cout<<"Renderer: "<<renderer<<"\nGL: "<<glGetString(GL_VERSION)<<std::endl;ck(renderer.find("NVIDIA")!=std::string::npos,"expected RTX diagnostic");
 auto start=std::chrono::steady_clock::now(),t0=start;
 auto vs=shader(GL_VERTEX_SHADER,read(d+"/context.vert"));auto t1=std::chrono::steady_clock::now();
 auto fs=shader(GL_FRAGMENT_SHADER,read(d+"/context.frag"));auto t2=std::chrono::steady_clock::now();
 GLuint program=glCreateProgram();glAttachShader(program,vs);glAttachShader(program,fs);glLinkProgram(program);GLint ok;glGetProgramiv(program,GL_LINK_STATUS,&ok);if(!ok){char log[16384];glGetProgramInfoLog(program,16384,nullptr,log);throw std::runtime_error(log);}
 auto t3=std::chrono::steady_clock::now();
 auto ms=[](auto a,auto b){return std::chrono::duration<double,std::milli>(b-a).count();};
 std::cout<<"Compile vertex ms "<<ms(t0,t1)<<" fragment ms "<<ms(t1,t2)<<" link ms "<<ms(t2,t3)<<" total ms "<<ms(t0,t3)<<std::endl;
 int cases,words;std::istringstream cs(read(d+"/counts.txt"));cs>>cases>>words;ck(cases>4&&cases<4096&&words>0&&words<=16384,"extent");
 auto raw=read(d+"/raw-state.u32"),payload=read(d+"/payload.u32");ck(raw.size()==size_t(cases)*125*4&&payload.size()==size_t(words)*4,"raw bytes");
 glUseProgram(program);texture(0,125,cases,GL_R32UI,GL_RED_INTEGER,raw.data());texture(1,words,1,GL_R32UI,GL_RED_INTEGER,payload.data());
 GLuint output=texture(2,6,cases,GL_RGBA32UI,GL_RGBA_INTEGER,nullptr),fbo;glGenFramebuffers(1,&fbo);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,output,0);ck(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"fbo");
 for(auto pair:std::vector<std::pair<std::string,int>>{{"RawStates",0},{"DagPayload",1},{"CaseCount",cases},{"WordCount",words}}){int loc=glGetUniformLocation(program,pair.first.c_str());ck(loc>=0,"uniform");glUniform1i(loc,pair.second);}
 GLuint vao;glGenVertexArrays(1,&vao);glBindVertexArray(vao);glViewport(0,0,6,cases);glDisable(GL_BLEND);glDisable(GL_DITHER);glDisable(GL_DEPTH_TEST);glEnable(GL_PROGRAM_POINT_SIZE);
 GLuint timer;glGenQueries(1,&timer);
 for(int i=0;i<5;i++){glBeginQuery(GL_TIME_ELAPSED,timer);glDrawArrays(GL_POINTS,0,cases*6);glEndQuery(GL_TIME_ELAPSED);glFinish();GLuint64 ns=0;glGetQueryObjectui64v(timer,GL_QUERY_RESULT,&ns);std::cout<<"Draw "<<i<<" GPU ms "<<double(ns)/1e6<<std::endl;}
 std::vector<unsigned> res(size_t(cases)*6*4);glReadPixels(0,0,6,cases,GL_RGBA_INTEGER,GL_UNSIGNED_INT,res.data());ck(glGetError()==GL_NO_ERROR,"draw/readback");
 std::ofstream out(d+"/gpu.u32",std::ios::binary);out.write(reinterpret_cast<char*>(res.data()),res.size()*sizeof(unsigned));out.close();
 struct rusage ru;getrusage(RUSAGE_SELF,&ru);std::cout<<"Peak RSS KiB "<<ru.ru_maxrss<<"\nActual source context DAG GPU readback "<<(cases*6)<<" face vertices; source final oracle not uploaded."<<std::endl;
 eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);eglDestroySurface(display,surf);eglDestroyContext(display,ctx);eglTerminate(display);
 }catch(std::exception&e){std::cerr<<e.what()<<"\n";return 1;}}
