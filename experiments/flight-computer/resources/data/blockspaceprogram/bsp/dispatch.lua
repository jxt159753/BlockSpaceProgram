local core = peripheral.find("bsp_test_computer")
if not os.getComputerLabel() then os.setComputerLabel("bsp588") end
local version = assert(fs.open("/bsp/version.txt", "r"))
local build = version.readLine()
version.close()
local boots = 0
if fs.exists("/boots") then
    local old = assert(fs.open("/boots", "r"))
    boots = tonumber(old.readLine())
    old.close()
end
local save = assert(fs.open("/boots", "w"))
save.writeLine(tostring(boots + 1))
save.close()
core.report("boot", table.concat({build, os.getComputerID(), boots, tostring(fs.isReadOnly("/bsp"))}, " "))
local profile = core.profile()
print(build .. " / " .. profile)
if profile == "latency" then
    for _, n in ipairs({1, 3, 5}) do
        local count = 60
        local start = core.tick()
        local t
        for i = 1, count do
            for j = 1, n do t = core.tick() end
        end
        core.report("latency", table.concat({n, count, t - start}, " "))
    end
    core.report("end", "latency")
elseif profile == "reload" then
    local f = assert(fs.open("/progress", "w"))
    f.writeLine("preflight")
    f.close()
    core.report("checkpoint", "preflight")
elseif profile == "restored" then
    local f = assert(fs.open("/progress", "r"))
    local saved = f.readLine()
    f.close()
    assert(saved == "preflight", "unexpected checkpoint")
    core.report("resume", saved)
elseif profile == "low" or profile == "high" or profile == "serial" or profile == "parallel" then
    assert(loadfile("/bsp/ascent.lua"))(core, profile)
elseif profile == "front" or profile == "side" or profile == "rear" then
    assert(loadfile("/bsp/dock.lua"))(core)
end
