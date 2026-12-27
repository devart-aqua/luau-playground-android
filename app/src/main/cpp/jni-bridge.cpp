#include <jni.h>

#include "luau_engine.h"

#include <cmath>
#include <string>

namespace
{
std::string jsonNumber(float value)
{
    return std::isfinite(value) ? std::to_string(value) : "0";
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_org_devartaqua_luauplayground_LuauRunner_runNative(
        JNIEnv* environment, jclass, jstring source)
{
    if (!source)
        return environment->NewStringUTF("Error: script is empty.");

    const char* sourceChars = environment->GetStringUTFChars(source, nullptr);
    if (!sourceChars)
        return nullptr;

    const playground::RunResult result =
            playground::runSource(sourceChars, environment->GetStringUTFLength(source));
    environment->ReleaseStringUTFChars(source, sourceChars);

    std::string json = "{\"output\":\"";
    for (char value : result.output)
    {
        if (value == '"' || value == '\\')
            json += '\\';
        if (value == '\n')
            json += "\\n";
        else if (value == '\r')
            json += "\\r";
        else if (value == '\t')
            json += "\\t";
        else if (static_cast<unsigned char>(value) >= 0x20)
            json += value;
    }
    json += "\",\"parts\":[";
    for (size_t index = 0; index < result.parts.size(); ++index)
    {
        if (index != 0)
            json += ',';
        const playground::ScenePart& part = result.parts[index];
        json += "{\"position\":[" + jsonNumber(part.position[0]) + ','
                + jsonNumber(part.position[1]) + ',' + jsonNumber(part.position[2])
                + "],\"size\":[" + jsonNumber(part.size[0]) + ','
                + jsonNumber(part.size[1]) + ',' + jsonNumber(part.size[2])
                + "],\"color\":[" + jsonNumber(part.color[0]) + ','
                + jsonNumber(part.color[1]) + ',' + jsonNumber(part.color[2]) + "]}";
    }
    json += "]}";
    return environment->NewStringUTF(json.c_str());
}
