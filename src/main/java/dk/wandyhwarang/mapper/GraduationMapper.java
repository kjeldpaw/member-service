package dk.wandyhwarang.mapper;

import dk.wandyhwarang.api.CreateGraduationRequest;
import dk.wandyhwarang.api.Examiner;
import dk.wandyhwarang.api.Graduation;
import dk.wandyhwarang.api.UpdateGraduationRequest;
import dk.wandyhwarang.entity.ExternalExaminerEntity;
import dk.wandyhwarang.entity.GraduationEntity;
import dk.wandyhwarang.entity.MemberEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.HashSet;
import java.util.Set;

@Mapper(componentModel = "cdi", uses = {BeltMapper.class, OptionalMapper.class})
public interface GraduationMapper {

    @Mapping(target = "graduatedBy", expression = "java(examiners(entity))")
    @Mapping(target = "previousGraduation", expression = "java(entity.getPreviousGraduation().map(this::map))")
    Graduation map(GraduationEntity entity);

    @Mapping(target = "external", constant = "false")
    @Mapping(target = "affiliation", ignore = true)
    @Mapping(target = "former", expression = "java(member.isFormer())")
    Examiner map(MemberEntity member);

    @Mapping(target = "external", constant = "true")
    @Mapping(target = "former", constant = "false")
    Examiner map(ExternalExaminerEntity examiner);

    /**
     * The Members and External Examiners who examined the Graduation, as one set.
     */
    default Set<Examiner> examiners(GraduationEntity entity) {
        final var examiners = new HashSet<Examiner>();
        if (entity.getGraduatedBy() != null) {
            entity.getGraduatedBy().forEach(member -> examiners.add(map(member)));
        }
        if (entity.getExternalExaminers() != null) {
            entity.getExternalExaminers().forEach(examiner -> examiners.add(map(examiner)));
        }
        return examiners;
    }

    // The belt, examiners and previous graduation are looked up by the service
    @Mapping(target = "graduatedBy", ignore = true)
    @Mapping(target = "externalExaminers", ignore = true)
    @Mapping(target = "belt", ignore = true)
    @Mapping(target = "previousGraduation", ignore = true)
    GraduationEntity map(CreateGraduationRequest request);

    @Mapping(target = "graduatedBy", ignore = true)
    @Mapping(target = "externalExaminers", ignore = true)
    @Mapping(target = "belt", ignore = true)
    @Mapping(target = "previousGraduation", ignore = true)
    GraduationEntity map(UpdateGraduationRequest request, @MappingTarget GraduationEntity entity);
}
