-- ============================================================================
-- SIMACMART: Datos Semilla SQLite (Cuentas y Modelo ML Base)
-- ============================================================================
INSERT OR IGNORE INTO cuentas (id_cuenta, usuario, nombre_completo, correo, password_hash, rol, activo)
VALUES
  (1, 'admin', 'Administrador del Sistema SIMACMART', 'admin@simacmart.upt.pe', '$2a$10$C4FuAitSuT0xysyR0LDi5.LhAqI5LMC9xv1.dfGFDIAt61rsH8Rwe', 'ADMINISTRADOR', 1),
  (2, 'operador', 'Operador de Campo Pachía', 'operador@simacmart.upt.pe', '$2a$10$D152X61f1jZw2uoekxV/HOao3f/TS78XCCNl6DVsKkfX6nLveQmN6', 'OPERADOR', 1),
  (3, 'investigador', 'Investigador de Recursos Hídricos UPT', 'investigador@simacmart.upt.pe', '$2a$10$Te4MuDwogflEJvSFEpkEruofsAARR8g8JXFC2CWkByej2zy8IT3ri', 'INVESTIGADOR', 1);

INSERT OR IGNORE INTO modelos_ml (id_modelo, algoritmo, version, fecha_entrenamiento, error_medio_litros, activo)
VALUES
  (1, 'RandomForestRegressor (Niebla Orográfica)', 'v1.4-pachia', CURRENT_TIMESTAMP, 1.250, 1);
