package dk.wandyhwarang.service;

import dk.wandyhwarang.TestData;
import dk.wandyhwarang.entity.MemberEntity;
import dk.wandyhwarang.mapper.MemberMapper;
import dk.wandyhwarang.repository.MemberRepository;
import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GuardianServiceImplTest {
    @Mock
    MemberAccess memberAccess;
    @Mock
    MemberMapper mapper;
    @Mock
    MemberRepository repository;
    @Mock
    RegisterService registerService;

    GuardianServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new GuardianServiceImpl(memberAccess, mapper, repository,
                new MemberLogins(repository, registerService, new Transactions() {
                    @Override
                    public <T> Uni<T> run(Supplier<Uni<T>> work) {
                        return work.get();
                    }
                }));
    }

    @Test
    void giveLoginKeepsTheLoginAndSaysTheSetupEmailWasNotSentWhenItFails() {
        final var userId = UUID.randomUUID().toString();
        final var member = TestData.member(TestData.club());
        member.setKeycloakUserId(null);
        member.setEmail(null);
        when(memberAccess.findLookedAfter(member.getId())).thenReturn(Uni.createFrom().item(member));
        when(repository.findByEmail("kim@example.com")).thenReturn(Uni.createFrom().nullItem());
        when(registerService.register("kim@example.com", member.getFirstName(), member.getLastName())).thenReturn(Uni.createFrom().item(userId));
        when(repository.flush()).thenReturn(Uni.createFrom().voidItem());
        when(repository.fetchDetails(any())).thenAnswer(invocation -> Uni.createFrom().item(invocation.<MemberEntity>getArgument(0)));
        when(mapper.map(any(MemberEntity.class))).thenReturn(TestData.member());
        when(registerService.sendSetupEmail(userId)).thenReturn(Uni.createFrom().failure(new RegisterException(500, "No SMTP server")));

        final var result = service.giveLogin(member.getId(), "kim@example.com").await().indefinitely();

        assertEquals(Optional.of(false), result.setupEmailSent());
        assertEquals(UUID.fromString(userId), member.getKeycloakUserId());
        assertEquals("kim@example.com", member.getEmail());
        verify(registerService, never()).unregister(anyString());
    }
}
