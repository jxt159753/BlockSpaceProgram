// Run with Node 22+. The game uses the committed PNGs, no generator is needed for a build.
import './interfaces.mjs';
import './facilities.mjs';
import './equipment.mjs';
import './hardware.mjs';
import './heavy-landing-leg.mjs';
import { syncSource } from './pixel.mjs';

for (const model of [
    'battery', 'probe_core', 'radioisotope_generator', 'heat_shield', 'tank_window', 'tank_wall',
    'command_seat', 'parachute', 'landing_leg', 'rcs_quad', 'nozzle_segment', 'nozzle_segment_item',
    'nozzle_segment_rim_north', 'nozzle_segment_rim_south', 'nozzle_segment_rim_east', 'nozzle_segment_rim_west',
]) syncSource(model);
