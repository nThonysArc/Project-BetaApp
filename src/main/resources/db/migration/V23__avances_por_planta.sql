-- Avances por planta (Fresco / Congelado): cada planta tiene su layout, su mensaje, su proyeccion y sus ingresos.

-- 1) Layout y mensaje de cada planta.
--    La principal de la sede (menor orden) usa "ingresos y stock"; las demas, "meta de proceso".
ALTER TABLE planta_proceso ADD COLUMN layout VARCHAR(20) NOT NULL DEFAULT 'INGRESOS_STOCK';
ALTER TABLE planta_proceso ADD COLUMN mensaje_plantilla VARCHAR(300);
UPDATE planta_proceso p
   SET layout = 'META_PROCESO'
 WHERE p.id <> (SELECT x.id FROM planta_proceso x
                 WHERE x.sede_id = p.sede_id AND x.activa
                 ORDER BY x.orden, x.id LIMIT 1);

-- 2) Interruptor del dia: descontar lo procesado en las otras plantas del stock de la principal.
ALTER TABLE proceso_diario ADD COLUMN descontar_otras_plantas BOOLEAN NOT NULL DEFAULT FALSE;

-- 3) Proyeccion (o meta de proceso) por planta. Lo digitado hasta hoy era de la planta principal.
CREATE TABLE proyeccion_planta (
    id                BIGSERIAL PRIMARY KEY,
    proceso_diario_id BIGINT NOT NULL REFERENCES proceso_diario(id) ON DELETE CASCADE,
    planta_id         BIGINT NOT NULL REFERENCES planta_proceso(id),
    jabas             NUMERIC(10,0) NOT NULL,
    CONSTRAINT uq_proyeccion_planta UNIQUE (proceso_diario_id, planta_id)
);
INSERT INTO proyeccion_planta (proceso_diario_id, planta_id, jabas)
SELECT pd.id,
       (SELECT x.id FROM planta_proceso x
         WHERE x.sede_id = c.sede_id AND x.activa
         ORDER BY x.orden, x.id LIMIT 1),
       pd.proyeccion_jabas
  FROM proceso_diario pd
  JOIN campana c ON c.id = pd.campana_id
 WHERE pd.proyeccion_jabas IS NOT NULL;

-- 4) Planta de destino de cada ingreso. Lo ya registrado entro a la principal.
ALTER TABLE materia_prima_plan ADD COLUMN planta_id BIGINT REFERENCES planta_proceso(id);
UPDATE materia_prima_plan m
   SET planta_id = (SELECT x.id FROM planta_proceso x
                      WHERE x.sede_id = c.sede_id AND x.activa
                      ORDER BY x.orden, x.id LIMIT 1)
  FROM proceso_diario pd
  JOIN campana c ON c.id = pd.campana_id
 WHERE pd.id = m.proceso_diario_id;
ALTER TABLE materia_prima_plan ALTER COLUMN planta_id SET NOT NULL;
CREATE INDEX idx_mp_plan_planta ON materia_prima_plan(planta_id);
ALTER TABLE materia_prima_plan DROP CONSTRAINT uq_mp_plan_proceso_variedad_cosecha;
ALTER TABLE materia_prima_plan
    ADD CONSTRAINT uq_mp_plan_proceso_variedad_cosecha_planta
    UNIQUE (proceso_diario_id, variedad_id, fecha_cosecha, planta_id);
