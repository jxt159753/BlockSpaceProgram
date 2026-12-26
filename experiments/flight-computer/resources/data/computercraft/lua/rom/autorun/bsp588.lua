local core = peripheral.find("bsp_test_computer")
if core and fs.exists("/bsp/dispatch.lua") then
    local ok, failure = pcall(dofile, "/bsp/dispatch.lua")
    if not ok then core.report("error", tostring(failure)) end
end
