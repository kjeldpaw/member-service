package dk.wandyhwarang.mapper;

import dk.wandyhwarang.api.Address;
import dk.wandyhwarang.entity.EmbeddedAddress;
import org.mapstruct.Mapper;

@Mapper(componentModel = "cdi")
public interface AddressMapper {

    Address map(EmbeddedAddress address);

    EmbeddedAddress map(Address address);

}
