-- ============================================================
-- V20: sedes/plantas.
--  * Catalogo de sedes (lo administra el super admin).
--  * Cada campana pertenece a una sede; las existentes quedan en 'Ica'.
--  * Una sola campana activa por producto Y sede (antes: solo por producto).
--  * Cada usuario (incluidos supervisores) trabaja en una sede o en todas.
-- ============================================================
CREATE TABLE sede (
    id          BIGSERIAL PRIMARY KEY,
    nombre      VARCHAR(60) NOT NULL,
    activa      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ DEFAULT now(),
    created_by  BIGINT REFERENCES usuario(id),
    updated_by  BIGINT REFERENCES usuario(id)
);

-- "Ica", "ica" e "ICA" son la misma sede.
CREATE UNIQUE INDEX uq_sede_nombre ON sede (lower(nombre));

INSERT INTO sede (nombre) VALUES ('Ica');

ALTER TABLE campana ADD COLUMN sede_id BIGINT REFERENCES sede(id);
UPDATE campana SET sede_id = (SELECT id FROM sede WHERE nombre = 'Ica');
ALTER TABLE campana ALTER COLUMN sede_id SET NOT NULL;

DROP INDEX uq_campana_activa_por_producto;
CREATE UNIQUE INDEX uq_campana_activa_por_producto_sede
    ON campana (producto_id, sede_id) WHERE activa = TRUE;

ALTER TABLE usuario ADD COLUMN sede_id BIGINT REFERENCES sede(id);
ALTER TABLE usuario ADD COLUMN todas_las_sedes BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE usuario SET todas_las_sedes = TRUE WHERE rol = 'SUPER_ADMIN';
UPDATE usuario SET sede_id = (SELECT id FROM sede WHERE nombre = 'Ica') WHERE rol <> 'SUPER_ADMIN';
CREATE INDEX idx_usuario_sede ON usuario (sede_id);
