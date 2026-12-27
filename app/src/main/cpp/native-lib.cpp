#include <jni.h>

#include <chrono>
#include <cstdlib>
#include <cstring>
#include <string>

#include "lua.h"
#include "luacode.h"
#include "lualib.h"

namespace
{
constexpr size_t kMaxSourceBytes = 256 * 1024;
constexpr size_t kMaxOutputBytes = 32 * 1024;
constexpr size_t kMaxVmBytes = 32 * 1024 * 1024;
constexpr int kMaxRunSeconds = 2;

struct RunContext
{
    std::string output;
    int partCount = 0;
    std::chrono::steady_clock::time_point deadline;
};

struct MemoryBudget
{
    size_t used = 0;
};

void* limitedAllocator(void* userData, void* pointer, size_t oldSize, size_t newSize)
{
    auto* budget = static_cast<MemoryBudget*>(userData);
    if (newSize == 0)
    {
        if (pointer)
        {
            budget->used = budget->used >= oldSize ? budget->used - oldSize : 0;
            std::free(pointer);
        }
        return nullptr;
    }

    const size_t previousSize = pointer ? oldSize : 0;
    if (newSize > previousSize && budget->used + (newSize - previousSize) > kMaxVmBytes)
        return nullptr;

    void* resized = std::realloc(pointer, newSize);
    if (resized)
        budget->used = budget->used - previousSize + newSize;
    return resized;
}

void appendOutput(RunContext& context, const char* text, size_t length)
{
    if (context.output.size() >= kMaxOutputBytes)
        return;

    const size_t available = kMaxOutputBytes - context.output.size();
    const size_t appendLength = length < available ? length : available;
    context.output.append(text, appendLength);
    if (appendLength < length && context.output.size() + 20 <= kMaxOutputBytes)
        context.output.append("\n[output truncated]");
}

int printFunction(lua_State* state)
{
    auto* context = static_cast<RunContext*>(lua_touserdata(state, lua_upvalueindex(1)));
    const int count = lua_gettop(state);
    for (int index = 1; index <= count; ++index)
    {
        if (index > 1)
            appendOutput(*context, "\t", 1);
        size_t length = 0;
        const char* value = luaL_tolstring(state, index, &length);
        if (value)
            appendOutput(*context, value, length);
        lua_pop(state, 1);
    }
    appendOutput(*context, "\n", 1);
    return 0;
}

int instanceNew(lua_State* state)
{
    auto* context = static_cast<RunContext*>(lua_touserdata(state, lua_upvalueindex(1)));
    const char* className = luaL_checkstring(state, 1);
    lua_newtable(state);
    lua_pushstring(state, className);
    lua_setfield(state, -2, "ClassName");
    lua_pushstring(state, className);
    lua_setfield(state, -2, "Name");

    if (std::strcmp(className, "Part") == 0 || std::strcmp(className, "MeshPart") == 0)
        ++context->partCount;
    return 1;
}

int vector3New(lua_State* state)
{
    const double x = luaL_optnumber(state, 1, 0);
    const double y = luaL_optnumber(state, 2, 0);
    const double z = luaL_optnumber(state, 3, 0);
    lua_newtable(state);
    lua_pushnumber(state, x);
    lua_setfield(state, -2, "X");
    lua_pushnumber(state, y);
    lua_setfield(state, -2, "Y");
    lua_pushnumber(state, z);
    lua_setfield(state, -2, "Z");
    return 1;
}

void executionInterrupt(lua_State* state, int)
{
    auto* context = static_cast<RunContext*>(lua_callbacks(state)->userdata);
    if (std::chrono::steady_clock::now() >= context->deadline)
        luaL_error(state, "execution time limit exceeded (2 seconds)");
}

void setClosure(lua_State* state, const char* name, lua_CFunction function, void* context)
{
    lua_pushlightuserdata(state, context);
    lua_pushcclosure(state, function, name, 1);
    lua_setglobal(state, name);
}

void setTableClosure(lua_State* state, const char* name, lua_CFunction function, void* context)
{
    lua_pushlightuserdata(state, context);
    lua_pushcclosure(state, function, name, 1);
    lua_setfield(state, -2, name);
}

void removeGlobal(lua_State* state, const char* name)
{
    lua_pushnil(state);
    lua_setglobal(state, name);
}

std::string runSource(const char* source, size_t sourceLength, int* partCount)
{
    if (sourceLength > kMaxSourceBytes)
        return "Error: source exceeds the 256 KiB limit.";

    MemoryBudget memoryBudget;
    RunContext context;
    context.deadline = std::chrono::steady_clock::now() + std::chrono::seconds(kMaxRunSeconds);
    lua_State* state = lua_newstate(limitedAllocator, &memoryBudget);
    if (!state)
        return "Error: could not create the Luau VM.";

    luaL_openlibs(state);

    setClosure(state, "print", printFunction, &context);

    lua_newtable(state);
    lua_setglobal(state, "workspace");

    lua_newtable(state);
    setTableClosure(state, "new", instanceNew, &context);
    lua_setglobal(state, "Instance");

    lua_newtable(state);
    setTableClosure(state, "new", vector3New, nullptr);
    lua_setglobal(state, "Vector3");

    removeGlobal(state, "debug");
    removeGlobal(state, "dofile");
    removeGlobal(state, "loadfile");
    removeGlobal(state, "os");
    removeGlobal(state, "require");

    luaL_sandbox(state);
    lua_callbacks(state)->userdata = &context;
    lua_callbacks(state)->interrupt = executionInterrupt;

    size_t bytecodeLength = 0;
    char* bytecode = luau_compile(source, sourceLength, nullptr, &bytecodeLength);
    if (!bytecode)
    {
        lua_close(state);
        return "Error: Luau compilation failed.";
    }

    const int loadStatus = luau_load(state, "=playground", bytecode, bytecodeLength, 0);
    std::free(bytecode);
    int status = loadStatus;
    if (status == 0)
        status = lua_pcall(state, 0, 0, 0);

    if (status != 0)
    {
        const char* error = lua_tostring(state, -1);
        if (!context.output.empty() && context.output.back() != '\n')
            appendOutput(context, "\n", 1);
        appendOutput(context, error ? error : "Unknown Luau error", error ? std::strlen(error) : 17);
    }

    *partCount = context.partCount;
    lua_close(state);
    return context.output;
}
} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_org_devartaqua_luauplayground_LuauRunner_runScript(
        JNIEnv* environment, jclass, jstring source, jintArray partCount)
{
    if (!source)
        return environment->NewStringUTF("Error: script is empty.");

    const char* sourceChars = environment->GetStringUTFChars(source, nullptr);
    if (!sourceChars)
        return nullptr;

    int count = 0;
    const std::string result = runSource(sourceChars, std::strlen(sourceChars), &count);
    environment->ReleaseStringUTFChars(source, sourceChars);
    if (partCount && environment->GetArrayLength(partCount) > 0)
    {
        const jint value = count;
        environment->SetIntArrayRegion(partCount, 0, 1, &value);
    }
    return environment->NewStringUTF(result.c_str());
}
