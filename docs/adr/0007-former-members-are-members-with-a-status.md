# Former Members are Members with a status

People who no longer train, and those who trained before the app existed,
are kept so their Belts and Graduations aren't lost, and so they can be
Examiners on old Graduations. They are Members marked Former rather than
records of their own, and they keep their Clubs. ADR 0006 chose the opposite
for External Examiners, because those people are never part of the register.
Former Members were part of it and can rejoin: making one Active again only
flips the status and keeps their history and id.

## Considered Options

- **A separate table, like External Examiners**: keeps every Member query
  as it is. But rejoining would mean moving the record and repointing its
  Clubs, Graduations, References and Examiner links. The two records could
  also drift apart, the way an External Examiner who joins a Club becomes a
  second record.
- **Delete people who leave**: loses their Graduation history and drops them
  from the Graduations they examined.

## Consequences

- Every Member query has to decide whether Former Members belong in it. The
  Eligible list and Guardian links leave them out. The Member list shows them
  only when asked to. The Examiner lookup shows them, marked Former.
- A Former Member has no Keycloak user. Marking a Member Former deletes theirs
  and takes their Role with it (ADR 0003). Making them Active again can give
  them a new login.
- For an Active Member, the email is still their login. A Former Member may
  keep an email with no Keycloak user behind it. The email stays unique among
  all Members, so it can become their login again when they are made Active.
  Made Active without a login, they lose it.
