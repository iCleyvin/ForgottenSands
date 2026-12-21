#include <stdafx.h>
#include <os/android_problem.h>
#include <os/logger.h>

#ifdef __ANDROID__
#include <SDL_system.h>
#include <jni.h>

bool TellPlayer(const char* code, const std::string& detail)
{
    LOGFN_ERROR("[problem] {}: {}", code, detail);
    os::logger::Flush();
    auto* env = static_cast<JNIEnv*>(SDL_AndroidGetJNIEnv());
    auto activity = static_cast<jobject>(SDL_AndroidGetActivity());
    if (!env || !activity)
        return false;
    // Java's own UTF-8 is "modified": plain ASCII is the same in both (paths and driver messages are ASCII)
    std::string ascii = detail;
    for (char& c : ascii)
        if ((unsigned char)c >= 0x80 || ((unsigned char)c < 0x20 && c != '\n'))
            c = '?';
    bool told = false;
    // the activity's own class: FindClass from a thread of the game would only see Android's classes
    jclass cls = env->GetObjectClass(activity);
    jmethodID problem = env->GetMethodID(cls, "problem", "(Ljava/lang/String;Ljava/lang/String;)V");
    if (problem)
    {
        jstring c = env->NewStringUTF(code), d = env->NewStringUTF(ascii.c_str());
        env->CallVoidMethod(activity, problem, c, d);
        told = !env->ExceptionCheck();
        env->DeleteLocalRef(c);
        env->DeleteLocalRef(d);
    }
    if (env->ExceptionCheck())
    {
        env->ExceptionDescribe();
        env->ExceptionClear();
    }
    env->DeleteLocalRef(cls);
    env->DeleteLocalRef(activity);
    if (!told)
        LOGN_ERROR("[problem] the app could not be asked to show it");
    return told;
}
#endif
