package com.wf.combinedassault.rail.train;

import com.wf.combinedassault.rail.consist.Consist;

import java.util.List;
import java.util.UUID;

/** Coupled cars, front first. */
public final class Train {

    /** {@code turned}: the car faces the back of the train. */
    public record Car(UUID id, boolean turned) {
    }

    final int id;
    Consist consist;
    TrainPath path;
    List<Car> cars;
    /** Changes with the cars and with which end is the front. */
    int revision;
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
