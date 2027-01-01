package com.wf.combinedassault.rocket.flight;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The shipped Soyuz, flown along {@link Guide} with a second's reaction on every press. */
class AscentTest {

    private static final double DT = 0.05;

    private static JsonObject json(String id) throws Exception {
        String path = "/combinedassault_packs/combinedassault/combinedassault/combinedassault/vehicles/" + id + ".json";
        try (Reader in = new InputStreamReader(Objects.requireNonNull(AscentTest.class.getResourceAsStream(path), path),
                StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    private static double of(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsDouble() : 0;
    }

    private static Stage stage(String id, double load) throws Exception {
        JsonObject json = json(id);
        JsonObject a = json.getAsJsonObject("attributes");
        return new Stage(id, json.getAsJsonObject("physics_info").get("mass").getAsDouble() + load, a.get("fuel").getAsDouble(),
                a.get("length").getAsDouble(), a.get("radius").getAsDouble(), of(a, "thrust"),
                of(a, "burn_rate"), Math.toRadians(of(a, "gimbal")), of(a, "drag_area"));
    }

    /** Core 0, boosters 1-4, third stage 5, fairing 6; the satellite rides as dry mass of the third stage. */
    private static RocketBody soyuz() throws Exception {
        Stack stack = new Stack(stage("soyuz_core", 0));
        Stage third = stage("soyuz_third_stage", 1200);
        JsonArray joints = json("soyuz_core").getAsJsonArray("mount_points");
        List<JsonObject> boosters = new ArrayList<>();
        joints.forEach(j -> {
            if (j.getAsJsonObject().get("id").getAsString().startsWith("booster")) {
                boosters.add(j.getAsJsonObject());
            }
        });
        for (JsonObject joint : boosters) {
            JsonArray at = joint.getAsJsonArray("offset");
            Quaterniond turn = new Quaterniond().rotationY(-Math.toRadians(joint.get("yaw").getAsDouble()))
                    .rotateZ(Math.toRadians(joint.get("roll").getAsDouble()));
            stack.join(stage("soyuz_booster", 0), 0,
                    new Vector3d(at.get(0).getAsDouble(), at.get(1).getAsDouble(), at.get(2).getAsDouble()), turn);
        }
        int upper = stack.join(third, 0, new Vector3d(0, 27.8, 0), new Quaterniond());
        stack.join(stage("soyuz_payload", 0), upper, new Vector3d(0, 6.7, 0), new Quaterniond());
        for (int i = 0; i < 5; i++) {
            stack.part(i).lit = true;
        }
        RocketBody body = new RocketBody(stack);
        body.position.set(0, 64, 0);
        return body;
    }

    private record Flight(double seconds, double y, Vector3d velocity, double fuelShare, Orbit orbit) {
    }

    /** @param lean degrees flown past the guide */
    private static Flight fly(double lean) throws Exception {
        RocketBody body = soyuz();
        Stage upper = stage("soyuz_third_stage", 1200);
        int press = 1;
        double wait = 1;
        Vector3d turn = new Vector3d();
        for (double t = 0; t < 400; t += DT) {
            Vector3d up = body.rotation.transform(new Vector3d(0, 1, 0));
            double want = Math.max(0, Guide.tilt(body.position.y, body.velocity.y, press >= 3) + lean);
            double off = want - Math.toDegrees(Math.atan2(up.z, up.y));
            turn.set(Math.toRadians(Math.clamp(off, -10, 10)), 0, 0);
            body.step(1, turn, 1.225 * Math.exp(-Math.max(0, body.position.y - 63) / 300), 9.8, DT);
            if (body.position.y < 63) {
                return new Flight(t, body.position.y, body.velocity, 0, null);
            }
            boolean due = switch (press) {
                case 1 -> body.stack.part(1).fuel() <= 0;
                case 2 -> body.velocity.y < 100;
                case 3 -> true;
                default -> Math.hypot(body.velocity.x, body.velocity.z) >= Orbit.SPEED || body.stack.part(0).fuel() <= 0;
            };
            if (!due || (wait -= DT) > 0) {
                continue;
            }
            wait = press == 3 ? 2 : 1;
            switch (press) {
                case 1 -> {
                    for (int k = 4; k >= 1; k--) {
                        body.split(k, 12000, new Vector3d(body.stack.part(k).place().x(), 0, body.stack.part(k).place().z()));
                    }
                }
                case 2 -> {
                    body = body.split(1, 10000, new Vector3d(0, 1, 0));
                    body.stack.part(0).lit = true;
                }
                case 3 -> body.split(1, 5000, new Vector3d(0, 1, 0));
                default -> {
                    double left = body.stack.part(0).fuel();
                    Orbit orbit = Orbit.of(body.position.y, body.velocity.x, body.velocity.y, body.velocity.z,
                            Orbit.trim(upper, left, 0));
                    return new Flight(t, body.position.y, body.velocity, left / upper.fuelMass(), orbit);
                }
            }
            press++;
        }
        throw new AssertionError("never finished");
    }

    @Test
    void aFlightOnTheGuideReachesLowOrbitInTwoToThreeMinutes() throws Exception {
        Flight flight = fly(0);
        System.out.println(flight);
        assertNotNull(flight.orbit(), flight.toString());
        assertTrue(flight.seconds() >= 120 && flight.seconds() <= 180, flight.toString());
        assertTrue(flight.orbit().tier() == Orbit.Tier.LEO && flight.orbit().fuel() > 0.6, flight.toString());
        assertTrue(flight.fuelShare() > 0.2, "nothing to spare for a sloppier pilot: " + flight);
    }

    @Test
    void liftoffThrustToWeightIsUntouched() throws Exception {
        RocketBody body = soyuz();
        assertTrue(body.stack.thrust() / (body.stack.mass() * 9.8) > 1.3);
    }

    @Test
    void aSloppierFlightStillGetsThere() throws Exception {
        Flight flight = fly(5);
        System.out.println("sloppy " + flight);
        assertNotNull(flight.orbit(), flight.toString());
    }

    @Test
    void flyingStraightUpOrFlatOverIsNoOrbit() throws Exception {
        Flight up = fly(-90);
        Flight flat = fly(70);
        System.out.println("up " + up + " flat " + flat);
        assertNull(up.orbit(), up.toString());
        assertNull(flat.orbit(), flat.toString());
    }
}
