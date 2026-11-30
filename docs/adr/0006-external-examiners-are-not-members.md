# External Examiners are not Members

Graduations are sometimes examined by people outside Wandy Hwa Rang, such as
a visiting master. They are kept as External Examiners: their own table
(name and an optional affiliation) with their own join table to Graduations,
next to the Members who examine. They are not Members without a Club. A
Graduation's `graduatedBy` stays one list of ids. member-service looks each
id up among Members, then External Examiners. The Examiner lookup
(`GET /api/v1/examiners`) returns both kinds, marked `external`.

## Considered Options

- **A Member without a Club**: reuses the Member table and the Examiner join
  as they are. But it breaks "every Member belongs to at least one Club".
  Every Member query (the Member list, Eligible, Guardians, Profiles, Role
  changes) would then have to filter these people out, and one forgotten
  filter leaks them into the register.

## Consequences

- Only an Admin manages External Examiners. member-service refuses to delete
  one while they are an Examiner on any Graduation. A deleted Member, by
  contrast, is still silently dropped from the Graduations they examined.
- If an External Examiner later joins a Club, they become a second, separate
  record as a Member. There is no merge.
