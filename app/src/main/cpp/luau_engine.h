#pragma once

#include <string>
#include <vector>

namespace playground
{
struct ScenePart
{
    float position[3];
    float size[3];
    float color[3];
};

struct RunResult
{
    std::string output;
    std::vector<ScenePart> parts;
};

RunResult runSource(const char* source, size_t sourceLength);
}
