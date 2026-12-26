local out = fs.open('qa.txt', 'w')
term.clear()
term.setCursorPos(1,1)
local function emit(fmt, ...)
  local line = string.format(fmt, ...)
  print(line)
  out.writeLine(line)
  out.flush()
end
local function run()
  term.setTextColor(colors.cyan)
  emit("BSP  |  JOINT TEST   /   CC:Tweaked")
  term.setTextColor(colors.white)
  local f
  for i=1,20 do
    f = peripheral.find("bsp_flight_terminal")
    if f then break end
    sleep(.15)
  end
  assert(f, "terminal not found")
  local function state() return assert(f.getJoints()[1]) end
  local function settle(target)
    for i=1,100 do
      sleep(.1)
      local r=state()
      if not r.moving and math.abs(r.position-target)<1 then return r end
    end
    error("timeout at "..state().position)
  end
  local r = state()
  emit("#%d %s  group=%d  preset=%.1f deg",r.number,r.kind,r.group,r.preset)
  assert(f.setJoint(1,45))
  r = settle(45)
  emit("setJoint(1,45)       %8.4f deg",r.position)
  emit("getJoints()          moving=%s",tostring(r.moving))
  assert(f.setJointGroup(1,true))
  emit("setJointGroup(true)  %8.4f deg",settle(60).position)
  assert(f.setJointGroup(1,false))
  emit("setJointGroup(false) %8.4f deg",settle(0).position)
  assert(f.spinJoint(1,2))
  sleep(11)
  r=state()
  local before=r.position
  sleep(1)
  emit("spinJoint(1,2)       %8.4f rpm",r.rpm)
  emit("position delta       %8.4f deg",state().position-before)
  assert(f.stopJoint(1))
  sleep(1)
  r=state()
  emit("stopJoint(1)         moving=%s",tostring(r.moving))
  assert(not r.moving and r.rpm==0)
  assert(not f.setJoint(99,0))
  emit("setJoint(99,0)       rejected")
  term.setTextColor(colors.lime)
  emit("DONE")
end
local ok,e = pcall(run)
if not ok then emit("FAILED %s",tostring(e)) end
out.close()
sleep(30)
