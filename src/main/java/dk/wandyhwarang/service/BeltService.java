package dk.wandyhwarang.service;

import dk.wandyhwarang.api.Belt;
import io.smallrye.mutiny.Uni;

import java.util.List;
import java.util.UUID;

public interface BeltService {

    Uni<List<Belt>> findAll();

    Uni<Belt> findById(UUID id);

}
