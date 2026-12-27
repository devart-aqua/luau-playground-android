#include "luau_engine.h"

#include <cmath>
#include <cstdlib>
#include <iostream>
#include <string>

namespace
{
void require(bool condition, const char* message)
{
    if (!condition)
    {
        std::cerr << "FAIL: " << message << '\n';
        std::exit(1);
    }
}

bool near(float actual, float expected)
{
    return std::fabs(actual - expected) < 0.01f;
}

void testSceneAndApi()
{
    const char* source =
            "local base = Vector3.new(1, 2, 3)\n"
            "local position = base + Vector3.xAxis * 2\n"
            "assert(math.abs(base.Magnitude - math.sqrt(14)) < 0.001)\n"
            "local part = Instance.new('Part')\n"
            "part.Position = position\n"
            "part.Size = Vector3.new(2, 3, 4)\n"
            "part.Color = Color3.fromRGB(255, 128, 0)\n"
            "part.Parent = workspace\n"
            "assert(part:IsA('BasePart'))\n"
            "assert(#workspace:GetChildren() == 1)\n"
            "print('scene-ok')\n";
    playground::RunResult result = playground::runSource(source, std::string(source).size());
    require(result.output.find("scene-ok") != std::string::npos,
            "simulator API script should run");
    require(result.parts.size() == 1, "one workspace part should be in the scene");
    require(near(result.parts[0].position[0], 3)
            && near(result.parts[0].position[1], 2)
            && near(result.parts[0].position[2], 3), "part position should reach the viewer");
    require(near(result.parts[0].size[0], 2)
            && near(result.parts[0].size[1], 3)
            && near(result.parts[0].size[2], 4), "part size should reach the viewer");
    require(near(result.parts[0].color[0], 1)
            && near(result.parts[0].color[1], 128.0f / 255.0f)
            && near(result.parts[0].color[2], 0), "Color3 RGB values should reach the viewer");
}

void testParentingAndDestroy()
{
    const char* source =
            "local folder = Instance.new('Folder')\n"
            "folder.Parent = workspace\n"
            "local part = Instance.new('Part', folder)\n"
            "assert(#folder:GetChildren() == 1)\n"
            "assert(#workspace:GetDescendants() == 2)\n"
            "part:Destroy()\n"
            "assert(#folder:GetChildren() == 0)\n";
    playground::RunResult result = playground::runSource(source, std::string(source).size());
    require(result.output.empty(), "parent and destroy API should complete without errors");
    require(result.parts.empty(), "nested or destroyed parts should not be rendered");

    const char* nested =
            "local folder = Instance.new('Folder', workspace)\n"
            "local part = Instance.new('Part', folder)\n"
            "part.Position = Vector3.new(1, 2, 3)\n";
    result = playground::runSource(nested, std::string(nested).size());
    require(result.parts.size() == 1, "parts nested under workspace should be rendered");
    require(near(result.parts[0].position[0], 1)
            && near(result.parts[0].position[1], 2)
            && near(result.parts[0].position[2], 3), "nested part transforms should be preserved");
}

void testErrorsAndLimits()
{
    const char* broken = "error('expected-test-error')";
    playground::RunResult error = playground::runSource(broken, std::string(broken).size());
    require(error.output.find("expected-test-error") != std::string::npos,
            "runtime errors should be returned to the editor");

    const char* infinite = "while true do end";
    playground::RunResult timeout =
            playground::runSource(infinite, std::string(infinite).size());
    require(timeout.output.find("execution time limit exceeded") != std::string::npos,
            "infinite scripts should time out");

    std::string oversized(256 * 1024 + 1, ' ');
    playground::RunResult tooLarge = playground::runSource(oversized.data(), oversized.size());
    require(tooLarge.output.find("256 KiB limit") != std::string::npos,
            "oversized scripts should be rejected");
}
}

int main()
{
    testSceneAndApi();
    testParentingAndDestroy();
    testErrorsAndLimits();
    std::cout << "All Luau playground engine tests passed.\n";
    return 0;
}
