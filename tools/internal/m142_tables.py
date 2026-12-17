"""Measures of the M142's launcher that its builder (m142_launcher.py, in Blender) and its painter (m142_paint.py) share.

scripts/m142.js repeats RAM_FOOT and RAM_HEAD, from the elevating hinge.
"""
TUBES = [(0.3169, -0.159), (0.0, -0.159), (-0.3169, -0.159), (0.3169, 0.159), (0.0, 0.159), (-0.3169, 0.159)]       # the pod item's, x to port
POD_Y, POD_F, POD_R = 1.930, 0.300, -4.020  # middle of the tubes, the pod's ends; a rocket is 4.28 long
RAM_FOOT, RAM_HEAD = (0.300, 1.352, -1.050), (0.300, 1.385, -2.130)
