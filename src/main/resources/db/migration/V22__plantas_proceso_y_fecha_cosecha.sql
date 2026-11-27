-- Plantas de proceso dentro de una sede (Fresco, Congelado...). Cada modulo pertenece a una.
CREATE TABLE planta_proceso (
    id          BIGSERIAL PRIMARY KEY,
    sede_id     BIGINT NOT NULL REFERENCES sede(id),
    nombre      VARCHAR(60) NOT NULL,
    orden       SMALLINT NOT NULL DEFAULT 1,
    activa      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ DEFAULT now(),
    created_by  BIGINT REFERENCES usuario(id),
    updated_by  BIGINT REFERENCES usuario(id)
);
CREATE UNIQUE INDEX uq_planta_proceso_sede_nombre ON planta_proceso (sede_id, lower(nombre));

-- Cada sede existente arranca con la planta Fresco y todos sus modulos quedan en ella.
INSERT INTO planta_proceso (sede_id, nombre, orden)
SELECT id, 'Fresco', 1 FROM sede;

ALTER TABLE maquina ADD COLUMN planta_id BIGINT REFERENCES planta_proceso(id);
UPDATE maquina m
   SET planta_id = p.id
  FROM campana c
  JOIN planta_proceso p ON p.sede_id = c.sede_id
 WHERE c.id = m.campana_id;
ALTER TABLE maquina ALTER COLUMN planta_id SET NOT NULL;
CREATE INDEX idx_maquina_planta ON maquina(planta_id);

-- Fecha de cosecha de cada ingreso; lo ya registrado corresponde al dia del proceso.
ALTER TABLE materia_prima_plan ADD COLUMN fecha_cosecha DATE;
UPDATE materia_prima_plan m
   SET fecha_cosecha = pd.fecha
  FROM proceso_diario pd
 WHERE pd.id = m.proceso_diario_id;
ALTER TABLE materia_prima_plan ALTER COLUMN fecha_cosecha SET NOT NULL;
ALTER TABLE materia_prima_plan DROP CONSTRAINT uq_mp_plan_proceso_variedad;
ALTER TABLE materia_prima_plan
    ADD CONSTRAINT uq_mp_plan_proceso_variedad_cosecha UNIQUE (proceso_diario_id, variedad_id, fecha_cosecha);
