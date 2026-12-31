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
static GLuint shader(GLenum type,const std::string&s){GLuint sh=glCreateShader(type);const char* q=s.c_str();glShaderSource(sh,1,&q,nullptr);glCompileShader(sh);GLint ok;glGetShaderiv(sh,GL_COMPILE_STATUS,&ok);if(!ok){char log[16384];glGetShaderInfoLog(sh,16384,nullptr,log);throw std::runtime_error(log);}return sh;}
static GLuint texture(int unit,int w,int h,GLenum internal,GLenum format,GLenum type,const void* ptr){
 GLuint tex;glGenTextures(1,&tex);glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,tex);
 glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
 glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
 glPixelStorei(GL_UNPACK_ALIGNMENT,1);glTexImage2D(GL_TEXTURE_2D,0,internal,w,h,0,format,type,ptr);ck(glGetError()==GL_NO_ERROR,"texture upload");return tex;
}
int main(int argc,char**argv){try{
 ck(argc==4||argc==5,"usage fixture geometry.u24 bvh.u24 [float texels per ray]");int stride=argc==5?std::stoi(argv[4]):2;ck(stride==2||stride==6,"ray stride");std::string d=argv[1];
 auto get=(PFNEGLGETPLATFORMDISPLAYEXTPROC)eglGetProcAddress("eglGetPlatformDisplayEXT");ck(get!=nullptr,"getplatform");
 EGLDisplay display=get(EGL_PLATFORM_SURFACELESS_MESA,EGL_DEFAULT_DISPLAY,nullptr);ck(display!=EGL_NO_DISPLAY,"display");
 EGLint a,b;ck(eglInitialize(display,&a,&b),"eglinit");ck(eglBindAPI(EGL_OPENGL_API),"bind gl");
 EGLint attrs[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_BIT,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_NONE};
 EGLConfig cfg;EGLint count;ck(eglChooseConfig(display,attrs,&cfg,1,&count)&&count,"config");
 EGLint ctxattr[]={EGL_CONTEXT_MAJOR_VERSION_KHR,3,EGL_CONTEXT_MINOR_VERSION_KHR,3,EGL_CONTEXT_OPENGL_PROFILE_MASK_KHR,EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT_KHR,EGL_NONE};
 EGLContext ctx=eglCreateContext(display,cfg,EGL_NO_CONTEXT,ctxattr);ck(ctx!=EGL_NO_CONTEXT,"context");
 EGLint sattr[]={EGL_WIDTH,128,EGL_HEIGHT,128,EGL_NONE};auto surf=eglCreatePbufferSurface(display,cfg,sattr);ck(surf!=EGL_NO_SURFACE,"surface");ck(eglMakeCurrent(display,surf,surf,ctx),"makecurrent");
 std::cout<<"Renderer: "<<glGetString(GL_RENDERER)<<"\nGL: "<<glGetString(GL_VERSION)<<std::endl;
 auto vs=shader(GL_VERTEX_SHADER,"#version 330 core\nvoid main(){vec2 p=vec2(gl_VertexID==1?3.0:-1.0,gl_VertexID==2?3.0:-1.0);gl_Position=vec4(p,0,1);}");
 auto fs=shader(GL_FRAGMENT_SHADER,read(d+"/ray.frag"));GLuint program=glCreateProgram();glAttachShader(program,vs);glAttachShader(program,fs);glLinkProgram(program);GLint ok;glGetProgramiv(program,GL_LINK_STATUS,&ok);if(!ok){char log[16384];glGetProgramInfoLog(program,16384,nullptr,log);throw std::runtime_error(log);}
 glUseProgram(program);auto geom=read(argv[2]),bvh=read(argv[3]);ck(geom.size()==5043579,"geometry bytes");
 ck(bvh.size()<=1024*1322*3&&bvh.size()>1024*1321*3,"bvh bytes");
 geom.resize(2048*1024*3,0);bvh.resize(1024*1322*3,0);
 texture(0,2048,1024,GL_RGB8,GL_RGB,GL_UNSIGNED_BYTE,geom.data());texture(1,1024,1322,GL_RGB8,GL_RGB,GL_UNSIGNED_BYTE,bvh.data());
 int n=std::stoi(read(d+"/ray-count.txt")),w=128,h=(n+w-1)/w;auto rays=read(d+"/rays.f32");ck(rays.size()==size_t(n)*stride*4*sizeof(float),"ray input");
 rays.resize(size_t(w)*h*stride*4*sizeof(float),0);texture(2,w*stride,h,GL_RGBA32F,GL_RGBA,GL_FLOAT,rays.data());
 GLuint output=texture(3,w,h,GL_RGBA32F,GL_RGBA,GL_FLOAT,nullptr);GLuint fbo;glGenFramebuffers(1,&fbo);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,output,0);ck(glCheckFramebufferStatus(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE,"fbo");
 for(auto pair:std::vector<std::pair<std::string,int>>{{"Geometry",0},{"Bvh",1},{"RayInput",2},{"RayCount",n}}){int loc=glGetUniformLocation(program,pair.first.c_str());ck(loc>=0,"uniform");glUniform1i(loc,pair.second);}
 GLuint vao;glGenVertexArrays(1,&vao);glBindVertexArray(vao);glViewport(0,0,w,h);glDisable(GL_BLEND);glDisable(GL_DITHER);glDisable(GL_DEPTH_TEST);
 glDrawArrays(GL_TRIANGLES,0,3);glFinish();std::vector<float> result(size_t(w)*h*4);glReadPixels(0,0,w,h,GL_RGBA,GL_FLOAT,result.data());ck(glGetError()==GL_NO_ERROR,"draw/readback");
 std::ofstream out(d+"/gpu.f32",std::ios::binary);out.write(reinterpret_cast<char*>(result.data()),n*4*sizeof(float));out.close();
 std::cout<<"Actual GPU original geometry BVH ray probe "<<n<<" raw shader results, diagnostic only"<<std::endl;
 eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);eglDestroySurface(display,surf);eglDestroyContext(display,ctx);eglTerminate(display);
 }catch(std::exception&e){std::cerr<<e.what()<<"\n";return 1;}}
