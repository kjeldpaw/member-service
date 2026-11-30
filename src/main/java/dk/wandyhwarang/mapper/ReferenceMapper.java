package dk.wandyhwarang.mapper;

import dk.wandyhwarang.api.CreateReferenceRequest;
import dk.wandyhwarang.api.Reference;
import dk.wandyhwarang.api.UpdateReferenceRequest;
import dk.wandyhwarang.entity.ReferenceEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "cdi")
public interface ReferenceMapper {

    Reference map(ReferenceEntity entity);

    @Mapping(target = "member", ignore = true)
    ReferenceEntity map(Reference data);

    @Mapping(target = "member", ignore = true)
    ReferenceEntity map(Reference data, @MappingTarget ReferenceEntity entity);

    // The member is set by the service
    @Mapping(target = "member", ignore = true)
    ReferenceEntity map(CreateReferenceRequest request);

    @Mapping(target = "type", ignore = true)
    @Mapping(target = "member", ignore = true)
    ReferenceEntity map(UpdateReferenceRequest request, @MappingTarget ReferenceEntity entity);
}
