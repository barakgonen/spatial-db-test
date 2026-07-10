CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE tracks (
    ship_id      VARCHAR(64) PRIMARY KEY,
    last_update  TIMESTAMPTZ NOT NULL,
    latitude     DOUBLE PRECISION NOT NULL,
    longitude    DOUBLE PRECISION NOT NULL,
    speed        DOUBLE PRECISION,
    heading      DOUBLE PRECISION,
    course       DOUBLE PRECISION,
    status       VARCHAR(16),
    confidence   DOUBLE PRECISION,
    geom         GEOGRAPHY(Point, 4326)
);

CREATE INDEX idx_tracks_geom ON tracks USING GIST (geom);

CREATE OR REPLACE FUNCTION tracks_set_geom() RETURNS trigger AS $$
BEGIN
    NEW.geom := ST_SetSRID(ST_MakePoint(NEW.longitude, NEW.latitude), 4326)::geography;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_tracks_set_geom
    BEFORE INSERT OR UPDATE ON tracks
    FOR EACH ROW EXECUTE FUNCTION tracks_set_geom();

CREATE TABLE track_history (
    id        BIGSERIAL PRIMARY KEY,
    ship_id   VARCHAR(64) NOT NULL,
    ts        TIMESTAMPTZ NOT NULL,
    latitude  DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    speed     DOUBLE PRECISION,
    heading   DOUBLE PRECISION,
    source    VARCHAR(32)
);

CREATE INDEX idx_track_history_ship_ts ON track_history (ship_id, ts DESC);
