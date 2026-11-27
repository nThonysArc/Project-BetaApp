-- ============================================================
-- V21: observaciones rapidas por producto (botones en el formulario de corte).
-- El texto se COPIA a la observacion del corte, por eso se pueden editar o borrar sin tocar el historial.
-- El permiso OBSERVACIONES_ADMINISTRAR no necesita migracion: el catalogo vive en el codigo (enum Permiso).
-- ============================================================
CREATE TABLE observacion_rapida (
    id          BIGSERIAL PRIMARY KEY,
    producto_id BIGINT       NOT NULL REFERENCES producto(id),
    etiqueta    VARCHAR(30)  NOT NULL,
    texto       VARCHAR(200) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ DEFAULT now(),
    created_by  BIGINT REFERENCES usuario(id),
    updated_by  BIGINT REFERENCES usuario(id)
);

-- Dos botones con el mismo nombre en un cultivo serian indistinguibles.
CREATE UNIQUE INDEX uq_observacion_rapida_etiqueta ON observacion_rapida (producto_id, lower(etiqueta));
