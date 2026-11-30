package dk.wandyhwarang.mapper;

import dk.wandyhwarang.api.ExternalExaminer;
import dk.wandyhwarang.api.ExternalExaminerRequest;
import dk.wandyhwarang.entity.ExternalExaminerEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "cdi")
public interface ExternalExaminerMapper {

    ExternalExaminer map(ExternalExaminerEntity entity);

    @Mapping(target = "id", ignore = true)
    ExternalExaminerEntity map(ExternalExaminerRequest request, @MappingTarget ExternalExaminerEntity entity);
}
