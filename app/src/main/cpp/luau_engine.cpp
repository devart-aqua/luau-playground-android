#include "luau_engine.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <sstream>
#include <utility>

#include "lua.h"
#include "luacode.h"
#include "lualib.h"

namespace playground
{
namespace
{
constexpr size_t kMaxSourceBytes = 256 * 1024;
constexpr size_t kMaxOutputBytes = 32 * 1024;
constexpr size_t kMaxVmBytes = 32 * 1024 * 1024;
constexpr int kMaxRunSeconds = 2;

struct RunContext
{
    std::string output;
    std::vector<int> instances;
    int workspaceRef = LUA_NOREF;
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
    const size_t appendLength = std::min(length, available);
    context.output.append(text, appendLength);
    if (appendLength < length && context.output.size() + 20 <= kMaxOutputBytes)
        context.output.append("\n[output truncated]");
}

int printFunction(lua_State* state)
{
    auto* context = static_cast<RunContext*>(lua_touserdata(state, lua_upvalueindex(1)));
    for (int index = 1; index <= lua_gettop(state); ++index)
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

double vectorComponent(lua_State* state, int index, const char* field)
{
    lua_getfield(state, index, field);
    const double value = luaL_optnumber(state, -1, 0);
    lua_pop(state, 1);
    return value;
}

void pushVector(lua_State* state, double x, double y, double z)
{
    lua_newtable(state);
    lua_pushnumber(state, x);
    lua_setfield(state, -2, "X");
    lua_pushnumber(state, y);
    lua_setfield(state, -2, "Y");
    lua_pushnumber(state, z);
    lua_setfield(state, -2, "Z");
    luaL_getmetatable(state, "Playground.Vector3");
    lua_setmetatable(state, -2);
}

int vectorIndex(lua_State* state)
{
    const char* key = luaL_checkstring(state, 2);
    const double x = vectorComponent(state, 1, "X");
    const double y = vectorComponent(state, 1, "Y");
    const double z = vectorComponent(state, 1, "Z");
    if (std::strcmp(key, "Magnitude") == 0)
        lua_pushnumber(state, std::sqrt(x * x + y * y + z * z));
    else if (std::strcmp(key, "Unit") == 0)
    {
        const double magnitude = std::sqrt(x * x + y * y + z * z);
        const double divisor = magnitude == 0 ? 1 : magnitude;
        pushVector(state, x / divisor, y / divisor, z / divisor);
    }
    else
        lua_pushnil(state);
    return 1;
}

int vectorAdd(lua_State* state)
{
    pushVector(state,
            vectorComponent(state, 1, "X") + vectorComponent(state, 2, "X"),
            vectorComponent(state, 1, "Y") + vectorComponent(state, 2, "Y"),
            vectorComponent(state, 1, "Z") + vectorComponent(state, 2, "Z"));
    return 1;
}

int vectorSubtract(lua_State* state)
{
    pushVector(state,
            vectorComponent(state, 1, "X") - vectorComponent(state, 2, "X"),
            vectorComponent(state, 1, "Y") - vectorComponent(state, 2, "Y"),
            vectorComponent(state, 1, "Z") - vectorComponent(state, 2, "Z"));
    return 1;
}

int vectorMultiply(lua_State* state)
{
    double scalar;
    if (lua_istable(state, 1))
        scalar = luaL_checknumber(state, 2);
    else
        scalar = luaL_checknumber(state, 1);
    const int vectorIndex = lua_istable(state, 1) ? 1 : 2;
    pushVector(state,
            vectorComponent(state, vectorIndex, "X") * scalar,
            vectorComponent(state, vectorIndex, "Y") * scalar,
            vectorComponent(state, vectorIndex, "Z") * scalar);
    return 1;
}

int vectorDivide(lua_State* state)
{
    const double scalar = luaL_checknumber(state, 2);
    if (scalar == 0)
    {
        luaL_error(state, "attempt to divide Vector3 by zero");
        return 0;
    }
    pushVector(state,
            vectorComponent(state, 1, "X") / scalar,
            vectorComponent(state, 1, "Y") / scalar,
            vectorComponent(state, 1, "Z") / scalar);
    return 1;
}

int vectorNegate(lua_State* state)
{
    pushVector(state, -vectorComponent(state, 1, "X"),
            -vectorComponent(state, 1, "Y"), -vectorComponent(state, 1, "Z"));
    return 1;
}

int vectorToString(lua_State* state)
{
    std::ostringstream value;
    value << "Vector3(" << vectorComponent(state, 1, "X") << ", "
          << vectorComponent(state, 1, "Y") << ", "
          << vectorComponent(state, 1, "Z") << ')';
    lua_pushstring(state, value.str().c_str());
    return 1;
}

void pushClosure(lua_State* state, const char* name, lua_CFunction function, void* context)
{
    lua_pushlightuserdata(state, context);
    lua_pushcclosure(state, function, name, 1);
}

void setClosure(lua_State* state, const char* name, lua_CFunction function, void* context)
{
    pushClosure(state, name, function, context);
    lua_setglobal(state, name);
}

void setTableClosure(lua_State* state, const char* name, lua_CFunction function, void* context)
{
    pushClosure(state, name, function, context);
    lua_setfield(state, -2, name);
}

int vectorNew(lua_State* state)
{
    pushVector(state, luaL_optnumber(state, 1, 0),
            luaL_optnumber(state, 2, 0), luaL_optnumber(state, 3, 0));
    return 1;
}

int colorNew(lua_State* state)
{
    lua_newtable(state);
    for (int index = 0; index < 3; ++index)
    {
        const double component = std::clamp(luaL_optnumber(state, index + 1, 0), 0.0, 1.0);
        lua_pushnumber(state, component);
        lua_setfield(state, -2, index == 0 ? "R" : index == 1 ? "G" : "B");
    }
    return 1;
}

int colorFromRgb(lua_State* state)
{
    lua_newtable(state);
    for (int index = 0; index < 3; ++index)
    {
        const double component = std::clamp(luaL_optnumber(state, index + 1, 0), 0.0, 255.0) / 255.0;
        lua_pushnumber(state, component);
        lua_setfield(state, -2, index == 0 ? "R" : index == 1 ? "G" : "B");
    }
    return 1;
}

int cframeNew(lua_State* state)
{
    double x = 0;
    double y = 0;
    double z = 0;
    if (lua_istable(state, 1))
    {
        x = vectorComponent(state, 1, "X");
        y = vectorComponent(state, 1, "Y");
        z = vectorComponent(state, 1, "Z");
    }
    else
    {
        x = luaL_optnumber(state, 1, 0);
        y = luaL_optnumber(state, 2, 0);
        z = luaL_optnumber(state, 3, 0);
    }
    lua_newtable(state);
    pushVector(state, x, y, z);
    lua_setfield(state, -2, "Position");
    lua_pushnumber(state, x);
    lua_setfield(state, -2, "X");
    lua_pushnumber(state, y);
    lua_setfield(state, -2, "Y");
    lua_pushnumber(state, z);
    lua_setfield(state, -2, "Z");
    return 1;
}

int cframeAngles(lua_State* state)
{
    (void)state;
    lua_newtable(state);
    pushVector(state, 0, 0, 0);
    lua_setfield(state, -2, "Position");
    lua_pushnumber(state, 0);
    lua_setfield(state, -2, "X");
    lua_pushnumber(state, 0);
    lua_setfield(state, -2, "Y");
    lua_pushnumber(state, 0);
    lua_setfield(state, -2, "Z");
    return 1;
}

void pushInstanceList(lua_State* state, RunContext* context, int parentIndex)
{
    parentIndex = lua_absindex(state, parentIndex);
    lua_newtable(state);
    int resultIndex = 1;
    for (int reference : context->instances)
    {
        lua_getref(state, reference);
        lua_getfield(state, -1, "Parent");
        const bool isChild = lua_rawequal(state, -1, parentIndex) != 0;
        lua_pop(state, 1);
        if (isChild)
        {
            lua_pushvalue(state, -1);
            lua_rawseti(state, -3, resultIndex++);
        }
        lua_pop(state, 1);
    }
}

int getChildren(lua_State* state)
{
    auto* context = static_cast<RunContext*>(lua_touserdata(state, lua_upvalueindex(1)));
    pushInstanceList(state, context, 1);
    return 1;
}

bool hasAncestor(lua_State* state, int instanceIndex, int ancestorIndex, size_t limit)
{
    instanceIndex = lua_absindex(state, instanceIndex);
    ancestorIndex = lua_absindex(state, ancestorIndex);
    lua_getfield(state, instanceIndex, "Parent");
    for (size_t depth = 0; depth <= limit; ++depth)
    {
        if (lua_rawequal(state, -1, ancestorIndex))
        {
            lua_pop(state, 1);
            return true;
        }
        if (!lua_istable(state, -1))
        {
            lua_pop(state, 1);
            return false;
        }
        lua_getfield(state, -1, "Parent");
        lua_remove(state, -2);
    }
    lua_pop(state, 1);
    return false;
}

int instanceIsA(lua_State* state)
{
    const char* requested = luaL_checkstring(state, 2);
    lua_getfield(state, 1, "ClassName");
    const char* actual = lua_tostring(state, -1);
    const bool matches = actual && (std::strcmp(actual, requested) == 0
            || (std::strcmp(requested, "BasePart") == 0
                && (std::strcmp(actual, "Part") == 0
                    || std::strcmp(actual, "MeshPart") == 0))
            || (std::strcmp(requested, "Instance") == 0));
    lua_pop(state, 1);
    lua_pushboolean(state, matches);
    return 1;
}

int instanceDestroy(lua_State* state)
{
    lua_pushnil(state);
    lua_setfield(state, 1, "Parent");
    lua_pushboolean(state, 1);
    lua_setfield(state, 1, "Destroyed");
    return 0;
}

int getDescendants(lua_State* state)
{
    auto* context = static_cast<RunContext*>(lua_touserdata(state, lua_upvalueindex(1)));
    lua_newtable(state);
    const int resultIndex = lua_absindex(state, -1);
    int resultCount = 0;
    for (int reference : context->instances)
    {
        lua_getref(state, reference);
        if (hasAncestor(state, -1, 1, context->instances.size()))
        {
            lua_pushvalue(state, -1);
            lua_rawseti(state, resultIndex, ++resultCount);
        }
        lua_pop(state, 1);
    }
    return 1;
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
    lua_pushboolean(state, 0);
    lua_setfield(state, -2, "Destroyed");
    setTableClosure(state, "GetChildren", getChildren, context);
    setTableClosure(state, "GetDescendants", getDescendants, context);
    setTableClosure(state, "IsA", instanceIsA, nullptr);
    setTableClosure(state, "Destroy", instanceDestroy, nullptr);

    const bool isPart = std::strcmp(className, "Part") == 0
            || std::strcmp(className, "MeshPart") == 0;
    if (isPart)
    {
        pushVector(state, 0, 0, 0);
        lua_setfield(state, -2, "Position");
        pushVector(state, 4, 1, 2);
        lua_setfield(state, -2, "Size");
        lua_newtable(state);
        lua_pushnumber(state, 0.64);
        lua_setfield(state, -2, "R");
        lua_pushnumber(state, 0.66);
        lua_setfield(state, -2, "G");
        lua_pushnumber(state, 0.68);
        lua_setfield(state, -2, "B");
        lua_setfield(state, -2, "Color");
    }

    lua_pushvalue(state, -1);
    context->instances.push_back(lua_ref(state, -1));
    if (!lua_isnoneornil(state, 2))
    {
        lua_pushvalue(state, 2);
        lua_setfield(state, -2, "Parent");
    }
    return 1;
}

void removeGlobal(lua_State* state, const char* name)
{
    lua_pushnil(state);
    lua_setglobal(state, name);
}

double getTableNumber(lua_State* state, int tableIndex, const char* key, double fallback)
{
    lua_getfield(state, tableIndex, key);
    const double value = lua_isnumber(state, -1) ? lua_tonumber(state, -1) : fallback;
    lua_pop(state, 1);
    return value;
}

void readVector(lua_State* state, int tableIndex, const char* key, float* result,
        float defaultX, float defaultY, float defaultZ)
{
    tableIndex = lua_absindex(state, tableIndex);
    lua_getfield(state, tableIndex, key);
    if (lua_istable(state, -1))
    {
        result[0] = static_cast<float>(vectorComponent(state, -1, "X"));
        result[1] = static_cast<float>(vectorComponent(state, -1, "Y"));
        result[2] = static_cast<float>(vectorComponent(state, -1, "Z"));
    }
    else
    {
        result[0] = defaultX;
        result[1] = defaultY;
        result[2] = defaultZ;
    }
    lua_pop(state, 1);
}

std::vector<ScenePart> collectScene(lua_State* state, RunContext& context)
{
    std::vector<ScenePart> parts;
    lua_getref(state, context.workspaceRef);
    const int workspaceIndex = lua_absindex(state, -1);

    for (int reference : context.instances)
    {
        lua_getref(state, reference);
        const int instanceIndex = lua_absindex(state, -1);
        const bool inWorkspace =
                hasAncestor(state, instanceIndex, workspaceIndex, context.instances.size());
        lua_getfield(state, instanceIndex, "ClassName");
        const char* className = lua_tostring(state, -1);
        const bool isPart = className && (std::strcmp(className, "Part") == 0
                || std::strcmp(className, "MeshPart") == 0);
        lua_pop(state, 1);
        lua_getfield(state, instanceIndex, "Destroyed");
        const bool destroyed = lua_toboolean(state, -1) != 0;
        lua_pop(state, 1);

        if (inWorkspace && isPart && !destroyed && parts.size() < 128)
        {
            ScenePart part{};
            readVector(state, instanceIndex, "Position", part.position, 0, 0, 0);
            readVector(state, instanceIndex, "Size", part.size, 4, 1, 2);
            lua_getfield(state, instanceIndex, "Color");
            if (lua_istable(state, -1))
            {
                part.color[0] = static_cast<float>(getTableNumber(state, -1, "R", 0.64));
                part.color[1] = static_cast<float>(getTableNumber(state, -1, "G", 0.66));
                part.color[2] = static_cast<float>(getTableNumber(state, -1, "B", 0.68));
            }
            else
            {
                part.color[0] = 0.64f;
                part.color[1] = 0.66f;
                part.color[2] = 0.68f;
            }
            lua_pop(state, 1);
            parts.push_back(part);
        }
        lua_pop(state, 1);
    }
    lua_pop(state, 1);
    return parts;
}

void executionInterrupt(lua_State* state, int)
{
    auto* context = static_cast<RunContext*>(lua_callbacks(state)->userdata);
    if (std::chrono::steady_clock::now() >= context->deadline)
        luaL_error(state, "execution time limit exceeded (2 seconds)");
}
}

RunResult runSource(const char* source, size_t sourceLength)
{
    RunResult result;
    if (sourceLength > kMaxSourceBytes)
    {
        result.output = "Error: source exceeds the 256 KiB limit.";
        return result;
    }

    MemoryBudget memoryBudget;
    RunContext context;
    context.deadline = std::chrono::steady_clock::now() + std::chrono::seconds(kMaxRunSeconds);
    lua_State* state = lua_newstate(limitedAllocator, &memoryBudget);
    if (!state)
    {
        result.output = "Error: could not create the Luau VM.";
        return result;
    }

    luaL_openlibs(state);
    pushClosure(state, "print", printFunction, &context);
    lua_setglobal(state, "print");

    lua_newtable(state);
    lua_pushvalue(state, -1);
    context.workspaceRef = lua_ref(state, -1);
    setTableClosure(state, "GetChildren", getChildren, &context);
    setTableClosure(state, "GetDescendants", getDescendants, &context);
    lua_setglobal(state, "workspace");

    lua_newtable(state);
    setTableClosure(state, "new", instanceNew, &context);
    lua_setglobal(state, "Instance");

    luaL_newmetatable(state, "Playground.Vector3");
    setTableClosure(state, "__index", vectorIndex, nullptr);
    setTableClosure(state, "__add", vectorAdd, nullptr);
    setTableClosure(state, "__sub", vectorSubtract, nullptr);
    setTableClosure(state, "__mul", vectorMultiply, nullptr);
    setTableClosure(state, "__div", vectorDivide, nullptr);
    setTableClosure(state, "__unm", vectorNegate, nullptr);
    setTableClosure(state, "__tostring", vectorToString, nullptr);
    lua_pop(state, 1);

    lua_newtable(state);
    setTableClosure(state, "new", vectorNew, nullptr);
    pushVector(state, 0, 0, 0);
    lua_setfield(state, -2, "zero");
    pushVector(state, 1, 1, 1);
    lua_setfield(state, -2, "one");
    pushVector(state, 1, 0, 0);
    lua_setfield(state, -2, "xAxis");
    pushVector(state, 0, 1, 0);
    lua_setfield(state, -2, "yAxis");
    pushVector(state, 0, 0, 1);
    lua_setfield(state, -2, "zAxis");
    lua_setglobal(state, "Vector3");

    lua_newtable(state);
    setTableClosure(state, "new", colorNew, nullptr);
    setTableClosure(state, "fromRGB", colorFromRgb, nullptr);
    setTableClosure(state, "FromRGB", colorFromRgb, nullptr);
    lua_setglobal(state, "Color3");

    lua_newtable(state);
    setTableClosure(state, "new", cframeNew, nullptr);
    setTableClosure(state, "Angles", cframeAngles, nullptr);
    lua_setglobal(state, "CFrame");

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
        result.output = "Error: Luau compilation failed.";
        lua_close(state);
        return result;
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
        appendOutput(context, error ? error : "Unknown Luau error",
                error ? std::strlen(error) : 17);
    }

    result.output = std::move(context.output);
    result.parts = collectScene(state, context);
    lua_close(state);
    return result;
}
}
