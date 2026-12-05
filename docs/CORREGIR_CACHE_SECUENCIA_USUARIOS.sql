-- Ajuste para la base existente. No recrear ni reiniciar la secuencia.
-- Personal y clientes comparten ID_USUARIO; no se garantiza numeracion sin huecos.
-- NOCACHE evita perder bloques de numeros en cache; rollback puede consumir IDs.
ALTER SEQUENCE PROYECTO_FINAL_RESCATE_VIAL_CR.ID_USUARIO_SEQ
    INCREMENT BY 1 NOCACHE NOCYCLE;

SELECT SEQUENCE_NAME, INCREMENT_BY, CACHE_SIZE, LAST_NUMBER
FROM USER_SEQUENCES
WHERE SEQUENCE_NAME = 'ID_USUARIO_SEQ';
