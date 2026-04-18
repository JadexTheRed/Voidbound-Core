package com.voidbound.api;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Immutable read-only snapshot of a profile's data at a point in time.
 * Returned by VoidboundAPI and VoidboundProvider methods.
 * Does not update if the underlying data changes — fetch a new snapshot when needed.
 */
public final class ProfileSnapshot {

    private final String profileId;
    private final UUID ownerUuid;
    private final String profileName;
    private final String charname;
    private final String origin;
    private final String age;
    private final String gender;
    private final String title;
    private final String faction;
    private final int hp;
    private final int maxHp;
    private final int maxSpeed;
    private final int traitSlots;
    private final long createdAt;

    /**
     * Constructs an immutable snapshot of a profile's data.
     *
     * @param profileId   unique profile identifier (e.g. "profile_UUID_counter")
     * @param ownerUuid   UUID of the player who owns this profile
     * @param profileName display name of the profile slot (not the character name)
     * @param charname    in-world character name; may be empty if not yet set
     * @param origin      character origin; may be empty if not yet set
     * @param age         character age string; may be empty if not yet set
     * @param gender      character gender string; may be empty if not yet set
     * @param title       character title; may be empty if not yet set
     * @param faction     character faction affiliation; may be empty if not yet set
     * @param hp          current HP value
     * @param maxHp       maximum HP value
     * @param maxSpeed    maximum movement speed (origin base + trait bonuses); 0 until origin is assigned
     * @param traitSlots  number of unlocked trait slots
     * @param createdAt   creation timestamp in milliseconds since epoch
     */
    public ProfileSnapshot(
            String profileId,
            UUID ownerUuid,
            String profileName,
            String charname,
            String origin,
            String age,
            String gender,
            String title,
            String faction,
            int hp,
            int maxHp,
            int maxSpeed,
            int traitSlots,
            long createdAt
    ) {
        this.profileId = profileId;
        this.ownerUuid = ownerUuid;
        this.profileName = profileName;
        this.charname = charname;
        this.origin = origin;
        this.age = age;
        this.gender = gender;
        this.title = title;
        this.faction = faction;
        this.hp = hp;
        this.maxHp = maxHp;
        this.maxSpeed = maxSpeed;
        this.traitSlots = traitSlots;
        this.createdAt = createdAt;
    }

    public String getProfileId()   { return profileId; }
    public UUID getOwnerUuid()     { return ownerUuid; }
    public String getProfileName() { return profileName; }
    public String getCharname()    { return charname; }
    public String getOrigin()      { return origin; }
    public String getAge()         { return age; }
    public String getGender()      { return gender; }
    public String getTitle()       { return title; }
    public String getFaction()     { return faction; }
    public int getHp()             { return hp; }
    public int getMaxHp()          { return maxHp; }
    public int getMaxSpeed()       { return maxSpeed; }
    public int getTraitSlots()     { return traitSlots; }
    public long getCreatedAt()     { return createdAt; }

    /**
     * Returns the value of the given ProfileField for this snapshot.
     * Returns an empty string if the field has no value.
     */
    public String getField(ProfileField field) {
        return switch (field) {
            case CHARNAME -> charname;
            case ORIGIN   -> origin;
            case AGE      -> age;
            case GENDER   -> gender;
            case TITLE    -> title;
            case FACTION  -> faction;
        };
    }

    /**
     * Constructs a ProfileSnapshot from the current row of the given ResultSet.
     * Reads all profile columns by name — call this instead of duplicating column reads in
     * each manager's private rowToSnapshot() helper.
     *
     * <p>Column names expected: profile_id, owner_uuid, profile_name, charname, origin, age,
     * gender, title, faction, hp, max_hp, max_speed, trait_slots, created_at.
     *
     * @param rs a ResultSet positioned on a valid row from the profiles table
     * @return an immutable snapshot of the row
     * @throws SQLException if any column is missing or a type mismatch occurs
     */
    public static ProfileSnapshot fromRow(ResultSet rs) throws SQLException {
        return new ProfileSnapshot(
                rs.getString("profile_id"),
                UUID.fromString(rs.getString("owner_uuid")),
                rs.getString("profile_name"),
                rs.getString("charname"),
                rs.getString("origin"),
                rs.getString("age"),
                rs.getString("gender"),
                rs.getString("title"),
                rs.getString("faction"),
                rs.getInt("hp"),
                rs.getInt("max_hp"),
                rs.getInt("max_speed"),
                rs.getInt("trait_slots"),
                rs.getLong("created_at")
        );
    }

    @Override
    public String toString() {
        return "ProfileSnapshot{id=" + profileId + ", name=" + profileName + ", char=" + charname + "}";
    }
}
