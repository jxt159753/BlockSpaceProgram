local core = ...
local phase = "settle"
local function limited(x, y, z)
    local distance = math.sqrt(x * x + y * y + z * z)
    local gain = math.min(0.35, 4 / math.max(0.001, distance))
    return x * gain, y * gain, z * gain, distance
end
local function abort(why)
    core.velocity("stop", 0, 0, 0)
    core.report("end", why)
end
local sideX, sideZ
while true do
    local t = core.docking()
    if t.speed then
        local x, y, z = 0, 0, 0
        local radial = math.sqrt(t.x * t.x + t.z * t.z)
        local d = 2 * t.radius
        if t.capture then
            return
        elseif phase == "settle" then
            if t.speed < 0.1 then phase = "align" end
        elseif phase == "align" then
            if t.angle < 0.5 then
                if t.y > 0 and radial < t.y * math.tan(math.rad(30)) then
                    phase = "approach"
                else
                    if radial > 1 then
                        sideX, sideZ = t.x / radial, t.z / radial
                    else
                        sideX, sideZ = 1, 0
                    end
                    phase = "detour"
                end
            end
        elseif phase == "detour" or phase == "standby" then
            local wx, wy, wz = 0, d, 0
            if phase == "detour" then wx, wy, wz = d * sideX, 0, d * sideZ end
            local remaining
            x, y, z, remaining = limited(wx - t.x, wy - t.y, wz - t.z)
            if remaining < 0.35 and t.speed < 0.25 then
                phase = phase == "detour" and "standby" or "approach"
            end
        elseif phase == "approach" then
            if t.axial < 10 and t.closing > 2 then return abort("fast") end
            if t.lateral > 3 then return abort("lateral") end
            y = -math.max(0.2, math.min(2, 0.1 * t.axial))
            x, z = -0.4 * t.x, -0.4 * t.z
        end
        core.velocity(phase, x, y, z)
    end
end
