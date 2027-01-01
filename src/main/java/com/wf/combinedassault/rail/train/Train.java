package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.CarSpec;
import com.wf.combinedassault.rail.consist.Consist;

import java.util.List;
import java.util.UUID;

/** Coupled cars, front first. */
public final class Train {

    /**
     * {@code turned}: the car faces the back of the train. {@code bogies}, {@code tracks}: of its {@link CarSpec};
     * {@code lead}: which of the tracks its train's path follows, from the car's left.
     */
    public record Car(UUID id, boolean turned, double bogies, int tracks, int lead) {

        Car turn() {
            return new Car(id, !turned, bogies, tracks, lead);
        }

        Car leadBy(int track) {
            return new Car(id, turned, bogies, tracks, track);
        }

        /** From its train's path to one of its tracks, m to the train's right. */
        double aside(double track) {
            return (turned ? lead - track : track - lead) * CarSpec.SPACING;
        }

        /** From its train's path to its own middle, m to the train's right. */
        public double middle() {
            return aside((tracks - 1) / 2.0);
        }
    }

    final int id;
    Consist consist;
    TrainPath path;
    List<Car> cars;
    /** Changes with the cars and with which end is the front. */
    int revision;
    /** What its other tracks hold, and the head it was found for. */
    List<Trains.Span> beside = List.of();
    double besideAt = Double.NaN;
    Trains.Survey survey;
    /** Not held back in the last tick. */
    boolean stepped = true;

    Train(int id, Consist consist, TrainPath path, List<Car> cars) {
        this.id = id;
        this.consist = consist;
        this.path = path;
        this.cars = cars;
    }

    public int id() {
        return id;
    }

    public Consist consist() {
        return consist;
    }

    public TrainPath path() {
        return path;
    }

    public List<Car> cars() {
        return cars;
    }

    public int indexOf(UUID car) {
        for (int i = 0; i < cars.size(); i++) {
            if (cars.get(i).id().equals(car)) {
                return i;
            }
        }
        return -1;
    }
}
