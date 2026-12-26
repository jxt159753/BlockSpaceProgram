local core, profile = ...
local target = profile == "high" and 20000 or 10000
local staging = profile == "serial" or profile == "parallel"
local turnSpeed, turnEnd, exponent, endPitch = 145, 4150, 1.5, 3
local maxQ, maxG = 12, 4
local stopStage = staging and 3 or 2
local phase, turnStart = "rise", nil
if staging then phase = "stage" end
if fs.exists("/progress") then
    local f = assert(fs.open("/progress", "r"))
    phase = f.readLine()
    turnStart = tonumber(f.readLine())
    f.close()
end
local function change(nextPhase)
    if phase == nextPhase then return end
    phase = nextPhase
    local f = assert(fs.open("/progress", "w"))
    f.writeLine(phase)
    f.writeLine(tostring(turnStart))
    f.close()
end
local function finish(reason)
    core.command("hold", 0, target, maxQ, maxG)
    core.report("end", reason)
end
core.report("resume", phase)
local emptySince
while true do
    local t = core.sample()
    if t.stage then
        if t.unavailable then return finish("unavailable") end
        if t.stage + 1 < stopStage and t.ready >= 0 and t.tick - t.ready >= 9 and t.tick - t.last >= 19 then
            core.stage()
        end
        if t.stage >= 2 then return finish("parachute") end
        if t.fuel <= 0 then
            if not staging then return finish("empty") end
            emptySince = emptySince or t.tick
            if t.tick - emptySince >= 40 then return finish("spent") end
        end
        local pitch = 90
        if not staging then
            if phase == "rise" and t.speed >= turnSpeed then
                turnStart = t.altitude
                change("turn")
            end
            if phase == "turn" then
                local f = math.max(0, math.min(1, (t.altitude - turnStart) / (turnEnd - turnStart)))
                pitch = 90 - (90 - endPitch) * f ^ exponent
                -- Even above the atmosphere the surface model can lower Ap before the handoff.
                if t.space and t.ap >= target - 10 then change("coast") end
            elseif phase == "coast" then
                if t.ap < target - 50 then
                    pitch = endPitch
                    change("turn")
                elseif t.timeToAp >= 0 and t.timeToAp <= 45 then
                    change("circularize")
                end
            elseif phase == "circularize" then
                if t.burn == "complete" then return finish("complete") end
                if t.burn == "missed" or t.burn == "no_thrust" then return finish(t.burn) end
            end
        end
        core.command(phase, pitch, target, maxQ, maxG)
    end
end
