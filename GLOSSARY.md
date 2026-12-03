# Member Service

Keeps the membership records of Wandy Hwa Rang: its clubs, members, belts
and graduations.

## Language

**Wandy Hwa Rang**:
The Taekwondo organisation that the Clubs belong to. Written `wandyhwarang`
where spaces are not allowed.
_Avoid_: Wandy Wha Rang, wandywharang (an earlier misspelling). The
Reference type `WandyWhaRang` is the API's stored value and stays as it is
on purpose; show it as "Wandy Hwa Rang".

**Club**:
A Taekwondo club within Wandy Hwa Rang, such as Randers Taekwondo Klub.
_Avoid_: Dojang, department

**Member**:
A person registered in Wandy Hwa Rang who belongs to one or more Clubs.
Not the same as the `member` login role, which any person who can log in has.
A Member may have a login, which is their email. An Admin, or an Instructor
for the Members of their own Clubs, can change it; the Member then verifies
the new address. A Member can't change their own. An Active Member without a
login, such as a child, has no email and is looked after by their Guardians.
A Former Member's email, if any, is only an address to reach them by.
_Avoid_: User, athlete, username, account, submember

**Active Member**:
A Member who trains in Wandy Hwa Rang today. A Member is either Active or
Former. The list of Members shows only Active Members unless you ask for all.
_Avoid_: Current member

**Former Member**:
A Member who no longer trains, such as someone who left years ago and whose
Graduations are still worth keeping. A Former Member keeps their Clubs,
Belts, Graduations and References, can still be an Examiner, and is never
Eligible. A Former Member has no login and so no Role, and is neither a
Guardian nor looked after by one: marking a Member Former takes away their
login, their Role and their Guardian links. They may keep an email to be
reached by. An Admin, or an Instructor for the Members of their own Clubs,
changes it without the address being verified, and no two Members share an
email. An Admin, or an Instructor for
the Members of their own Clubs, can add a Former Member, mark an Active
Member as Former, or make a Former Member Active again and, optionally, give
them a login. Only an Admin can mark an Instructor or Admin as Former, and
nobody can mark themselves.
_Avoid_: Previous member, inactive member, archived member, resigned member

**Guardian**:
A Member who looks after another Member's record, such as a parent of a
child who trains. A Member can have several Guardians and a Guardian can
look after several Members. A Guardian sees and edits the Profile of each
Member they look after as if it were their own, and can give a Member
without a login their own login. A Guardian stays a Guardian, also once the
Member has their own login, until an Instructor or Admin ends it. Only an
Instructor or Admin makes a Member someone's Guardian, and the two need not
share a Club.
_Avoid_: Parent, family, household, submember

**Profile**:
The Member record of the person who is logged in, as they see it
themselves. Everyone who can log in should be a Member; someone who logs in
without a Member record creates their Profile first.
_Avoid_: Account, user data

**Setup Email**:
The email a Member gets when they are given a login, which lets them set
their password and confirm their email address, and then links back to the
app. Its link expires, so an Admin, or an Instructor for the Members of
their own Clubs, can send it again at any time while the Member has a
login. A Guardian cannot send it again.
_Avoid_: Invite, welcome email, activation email

**Reference**:
A Member's number in an outside register, either Wandy Hwa Rang's or
Kukkiwon's.
_Avoid_: Registration, ID

## Grading

**Belt**:
A Mon, Kup, Poom or Dan grade a Member can hold. Each Belt has a minimum
time a Member holds it before grading to the next.
_Avoid_: Grade, rank

**Poom**:
The black-belt grade, 1. to 4. Poom, for a Member under 15 on the day of the
Graduation; from 15 the next black belt is a Dan. A Member whose age is not
known goes for a Dan.
_Avoid_: Junior Dan

**Graduation**:
A Member's promotion to a Belt on a given date, examined by one or more
Examiners. A Member's Graduations, latest first, form their Graduation
history.
_Avoid_: Grading, exam, promotion

**Eligible**:
An Active Member is Eligible for their next Belt on a given date when, by
one calendar month after that date, they will have held their current Belt
for at least its minimum time. Time spent as a Former Member counts, so a
Member who returns after a break may be Eligible at once. A Former Member is
never Eligible.
_Avoid_: Qualified, ready, candidate

**Examiner**:
A Member or External Examiner who examined a Graduation.
_Avoid_: Grader, graduatedBy

**External Examiner**:
A person outside Wandy Hwa Rang who can examine Graduations, such as a
visiting master. Not a Member: no Club, no login and no Role, so not in the
list of Members. Known by name and, optionally, their affiliation, such as
Kukkiwon or another club. Only an Admin adds, changes or removes one, and
not while they are an Examiner on a Graduation.
_Avoid_: Guest, external member, instructor (for this person)

## Roles

**Role**:
What a Member may do: Plain Member, Instructor or Admin. A Member with a
login has exactly one Role, and each Role can do everything the Roles below
it can.
A Member without a login has no Role; they become a Plain Member when they
get one.
Only an Admin gives a Member a Role, and never to themselves.
_Avoid_: Permission, access level

**Plain Member**:
A Member whose Role is neither Instructor nor Admin. They see and edit only
their own Profile and the Profiles of the Members they are Guardian of.
_Avoid_: Member (for the Role), user

**Admin**:
A Member who manages all Clubs and Members, not just those of their own
Clubs.

**Instructor**:
A Member who manages the Members of their own Clubs. An Instructor is an
Instructor in every Club they belong to.
_Avoid_: Trainer, coach
