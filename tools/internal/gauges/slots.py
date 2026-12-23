"""Where the panels sit (place.py)."""

KEEP = ()                                                  # built only when named on the command line


def desk(x, c, n, w, h, floor, texel, toe=0.10):
    """Console prism whose sloped top carries panels of height h centred on c = (y, z); n = (ny, nz)."""
    k = (n[0] ** 2 + n[1] ** 2) ** 0.5
    up, h = (-n[1] / k, n[0] / k), h / 2 + 0.03
    a, b = (c[0] - up[0] * h, c[1] - up[1] * h), (c[0] + up[0] * h, c[1] + up[1] * h)
    ring = lambda y0, z0, y1, z1: [(x - w / 2, y0, z0), (x + w / 2, y0, z0), (x + w / 2, y1, z1), (x - w / 2, y1, z1)]
    return ring(floor, a[1] + toe, floor, b[1] + 0.02), ring(a[0], a[1], b[0], b[1]), texel


def slab(x0, y0, z0, x1, y1, z1, texel):
    ring = lambda y: [(x0, y, z0), (x1, y, z0), (x1, y, z1), (x0, y, z1)]
    return ring(y0), ring(y1), texel


def plate(c, n, w, h, t, texel):
    """Thin board; front face centred on c."""
    k = sum(q * q for q in n) ** 0.5
    n = [q / k for q in n]
    r = (n[2], 0, -n[0])
    k = (r[0] ** 2 + r[2] ** 2) ** 0.5
    r = [q / k for q in r]
    u = (n[1] * r[2] - n[2] * r[1], n[2] * r[0] - n[0] * r[2], n[0] * r[1] - n[1] * r[0])
    ring = lambda d: [tuple(c[i] + r[i] * a * w / 2 + u[i] * b * h / 2 - n[i] * d for i in range(3)) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))]
    return ring(0), ring(t), texel


MEKO, VISBY, OSA, SUB = (0.2832, 0.5332), (0.75586, 0.92383), (0.47461, 0.74023), (0.02148, 0.37695)
MN, VN, ON, SN = (0.55, -0.835), (0.525, -0.85), (0.6, -0.8), (0.42, -0.907)

BOXES = {
    "meko_a200": [("bridge_consoles", "BRIDGE", "meko_a200_painted", [desk(x, (15.84, 17.62), MN, 1.20, 0.36, 15.60, MEKO, 0.04) for x in (1.6, -1.6)])],
    "visby": [("bridge_consoles", "SUPERSTRUCTURE", "visby_painted", [desk(x, (9.98, 5.88), VN, 1.20, 0.36, 9.25, VISBY) for x in (0.9, -0.9)]
               + [slab(-2.6, 9.20, 3.0, 2.6, 9.25, 7.0, (0.25195, 0.21289))])],
    "osa": [("bridge_consoles", "SUPERSTRUCTURE", "osa_painted", [desk(0.6, (4.66, 9.05), ON, 0.92, 0.30, 3.48, OSA)])],
    "f22a": [("upper_bezel", "body", "paint", [plate((0, 2.583, 0.735), (0, 0.2595, -0.9657), 0.38, 0.27, 0.004, (0.98828, 0.89453))])],
    "mi24": [("operator_board", "body", "paint", [desk(0, (1.50, 5.22), (0.4, -0.917), 0.42, 0.15, 1.24, (0.03516, 0.08984))])],
    "narcosub": [("bridge_consoles", "WHEELHOUSE", "narcosub_painted", [desk(0, (2.86, -1.12), SN, 0.76, 0.26, 2.58, SUB)])],
}


def bridge(name, node, x, y, z, n, tag):
    """Conning display left, contact picture right."""
    return [(tag, node, (x + 0.20, y, z), (0, *n), 0.72, 0.36, name, "mfd", 20), (tag + "_ppi", node, (x - 0.38, y, z), (0, *n), 0.36, 0.36, "ship_ppi", "mfd", 5)]


KN, SO = (0, 0.1224, -0.9925), (-0.9925, 0.1224, 0)
NN, NZ, NI = (0, 0.7682, -0.6402), (0, 0, -1), "interior_island"
SLOTS = {
    "bob_semple": [("dash", "interior", (0.505, 2.060, 0.956), (0, 0, -1), 0.312, 0.142, "bob_semple_dash", "dash", 20)],
    "m113": [("dash", "interior", (-0.9758, 1.500, 1.5214), (0.515, 0, -0.8572), 0.322, 0.262, "m113_dash", "dash", 20)],
    "t90": [("dash", "interior_hull", (0.6318, 0.780, 2.077), (-0.4695, 0, -0.8829), 0.420, 0.280, "t90_dash", "dash", 20)],
    "t84": [("dash", "interior_hull", (0.425, 0.877, 2.530), (0, 0, -1), 0.240, 0.210, "t84_dash", "dash", 20)],
    "merkava": [("dash", "interior_hull", (0.5316, 1.1930, 2.7690), (0, -0.2419, -0.9703), 0.510, 0.152, "merkava_dash", "dash", 20)],
    "m1a2": [("driver", "interior_hull", (0.5217, 0.8576, 2.3224), (-0.4317, -0.1736, -0.8851), 0.340, 0.250, "m1a2_did", "dash", 20),
             ("driver_right", "interior_hull", (-0.5217, 0.8426, 2.3124), (0.4317, -0.1736, -0.8851), 0.300, 0.270, "m1a2_power", "dash", 20),
             ("hydraulics", "interior_hull", (-0.9445, 1.070, 2.020), (1, 0, 0), 0.250, 0.190, "m1a2_hydraulics", "dash", 10)],
    "kilo": [("helm", "interior_control", (0.6634, 1.085, 10.095), KN, 1.150, 0.655, "kilo_helm", "mfd", 20),
             ("planes", "interior_control", (-0.6660, 1.085, 10.095), KN, 1.150, 0.655, "kilo_planes", "mfd", 20),
             ("status", "interior_control", (0.170, 1.800, 10.933), NZ, 1.900, 0.380, "kilo_status", "mfd", 5),
             ("sonar", "interior_control", (2.2522, 1.1436, 6.450), SO, 0.440, 0.440, "ship_ppi", "mfd", 5)],
    "nimitz": [("steer", NI, (-27.960, 30.5192, -39.6277), NN, 0.620, 0.380, "nimitz_steer", "mfd", 20),
               ("lee", NI, (-28.680, 30.5192, -39.6277), NN, 0.620, 0.380, "nimitz_lee", "mfd", 20),
               ("strip", NI, (-28.320, 30.740, -39.348), NZ, 0.700, 0.120, "nimitz_strip", "mfd", 10),
               ("scope_1", NI, (-30.200, 30.542, -39.570), (0, 1, 0), 0.420, 0.420, "ship_ppi", "mfd", 5),
               ("scope_2", NI, (-30.900, 30.542, -39.570), (0, 1, 0), 0.420, 0.420, "ship_ppi", "mfd", 5),
               ("scope_3", NI, (-32.112, 30.670, -39.492), NZ, 0.420, 0.340, "ship_ppi_wide", "mfd", 5),
               ("scope_4", NI, (-32.688, 30.670, -39.492), NZ, 0.420, 0.340, "ship_ppi_wide", "mfd", 5),
               ("chart_1", NI, (-25.624, 30.670, -39.492), NZ, 0.420, 0.340, "ship_chart", "mfd", 5),
               ("chart_2", NI, (-25.176, 30.670, -39.492), NZ, 0.420, 0.340, "ship_chart", "mfd", 5)],
    "meko_a200": bridge("meko_conning", "BRIDGE", 1.6, 15.84, 17.62, MN, "helm") + bridge("meko_conning", "BRIDGE", -1.6, 15.84, 17.62, MN, "officer"),
    "visby": bridge("visby_conning", "SUPERSTRUCTURE", 0.9, 9.98, 5.88, VN, "helm") + bridge("visby_conning", "SUPERSTRUCTURE", -0.9, 9.98, 5.88, VN, "officer"),
    "osa": [("helm", "SUPERSTRUCTURE", (0.6, 4.66, 9.05), (0, *ON), 0.860, 0.300, "osa_helm", "mfd", 20)],
    "narcosub": [("helm", "WHEELHOUSE", (0, 2.86, -1.12), (0, *SN), 0.700, 0.260, "narcosub_helm", "mfd", 20)],
    "mi24": [("map", "body", (-0.184, 1.8469, 3.9008), (0, 0.191, -0.9816), 0.207, 0.153, "mi24_map", "mfd", 10),
             ("operator", "body", (0, 1.50, 5.22), (0, 0.4, -0.917), 0.380, 0.150, "mi24_operator", "mfd", 20)],
    "ah64d": [("cpg_ufd", "body", (-0.3324, 1.9493, 1.742), (-0.0568, 0.2586, -0.9643), 0.114, 0.061, "ah64d_cpg_ufd", "mfd", 20),
              ("cpg_keyboard", "body", (0.4378, 1.6904, 1.6815), (0, 0.2191, -0.9757), 0.098, 0.042, "ah64d_keyboard", "mfd", 5)],
    "mv22": [("strip_copilot", "body", (0.4915, 1.9262, 0.8142), (0, 0.4975, -0.8675), 0.160, 0.031, "mv22_strip", "mfd", 10),
             ("strip_pilot", "body", (-0.5215, 1.9262, 0.8142), (0, 0.4975, -0.8675), 0.160, 0.031, "mv22_strip", "mfd", 10),
             ("cdu", "body", (-0.225, 1.6220, 0.5591), (0, 0.9194, -0.3932), 0.114, 0.129, "mv22_cdu", "mfd", 5)],
    "w3": [("cluster", "body", (-0.271, 1.3756, 2.847), (0, 0.306, -0.952), 0.146, 0.154, "w3_cluster", "mfd", 10)],
}
# Seat -> eye of an operator station without a view socket.
VIEWS = {"osa": [("helm", (0.6, 5.15, 8.4))]}
# Materials named screen_<slot>[.NNN] whose textureSlot an export dropped.
RESLOT = ("mh60l",)
# Loose pieces wholly inside a box (low, high) -> moved out of it: controls hiding a panel from the seat.
MOVES = {"m1a2": [("interior_hull", (-0.43, 0.815, 1.975), (0.43, 0.965, 2.17), (0, -0.17, 0))]}
