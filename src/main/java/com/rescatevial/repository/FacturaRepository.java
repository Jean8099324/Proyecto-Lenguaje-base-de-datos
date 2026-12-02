
package com.rescatevial.repository;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.stereotype.Repository;

import com.rescatevial.domain.Factura;

/*
 * PANTALLA 24: FACTURACION
 *
 * DESCRIPCION:
 * REPOSITORIO ENCARGADO DE EJECUTAR
 * LOS PROCEDIMIENTOS ALMACENADOS
 * DE FACTURACION EN ORACLE.
 *
 * INCLUYE CONSULTA, REGISTRO,
 * MODIFICACION, ANULACION Y GENERACION
 * AUTOMATICA DE FACTURAS DESDE PROFORMAS.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Repository
public class FacturaRepository {

        // CONEXION A LA BASE DE DATOS
        private final DataSource dataSource;

        public FacturaRepository(DataSource dataSource) {

                this.dataSource = dataSource;
        }

        /*
         * MAPEAR LOS DATOS DE ORACLE A JAVA
         */
        private Factura mapearFactura(ResultSet rs)
                        throws SQLException {

                Factura factura = new Factura();

                factura.setIdFactura(
                                rs.getLong("ID_FACTURA"));

                Date fecha = rs.getDate("FECHA_FACTURA");

                if (fecha != null) {

                        factura.setFechaFactura(
                                        fecha.toLocalDate());
                }

                factura.setHoraFactura(
                                rs.getString("HORA_FACTURA"));

                factura.setSubtotal(
                                rs.getBigDecimal("SUBTOTAL"));

                factura.setTotalDeducciones(
                                rs.getBigDecimal("TOTAL_DEDUCCIONES"));

                factura.setTotalImpuestos(
                                rs.getBigDecimal("TOTAL_IMPUESTOS"));

                factura.setTotalFactura(
                                rs.getBigDecimal("TOTAL_FACTURA"));

                factura.setIdVenta(
                                rs.getLong("ID_VENTA"));

                factura.setIdEstado(
                                rs.getLong("ID_ESTADO"));

                // NOMBRE DEL ESTADO: SOLO SI EL PROCEDIMIENTO LO DEVUELVE
                if (tieneColumna(rs, "NOMBRE_ESTADO")) {

                        factura.setNombreEstado(
                                        rs.getString("NOMBRE_ESTADO"));
                }

                return factura;
        }

        /*
         * VERIFICAR SI EL CURSOR TRAE UNA COLUMNA
         */
        private boolean tieneColumna(ResultSet rs, String columna)
                        throws SQLException {

                var metadatos = rs.getMetaData();

                for (int i = 1; i <= metadatos.getColumnCount(); i++) {

                        if (columna.equalsIgnoreCase(metadatos.getColumnLabel(i))) {
                                return true;
                        }
                }

                return false;
        }

        /*
         * CONSULTAR TODAS LAS FACTURAS
         *
         * DESCRIPCION:
         * OBTIENE LAS FACTURAS REGISTRADAS
         * MEDIANTE UN CURSOR DE ORACLE.
         */
        public List<Factura> listar()
                        throws SQLException {

                List<Factura> facturas = new ArrayList<>();

                String sql = "{call "
                                + OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL
                                + ".FIDE_OBTENER_FACTURAS_SP(?)}";

                try (
                                Connection conexion = dataSource.getConnection();

                                CallableStatement procedimiento = conexion.prepareCall(sql)) {

                        procedimiento.registerOutParameter(
                                        1,
                                        Types.REF_CURSOR);

                        procedimiento.execute();

                        try (ResultSet rs = (ResultSet) procedimiento.getObject(1)) {

                                while (rs.next()) {

                                        facturas.add(
                                                        mapearFactura(rs));
                                }
                        }
                }

                return facturas;
        }

        /*
         * CONSULTAR FACTURA POR ID
         *
         * DESCRIPCION:
         * OBTIENE LA INFORMACION DE UNA
         * FACTURA MEDIANTE SU IDENTIFICADOR.
         */
        public Factura buscarPorId(Long idFactura)
                        throws SQLException {

                String sql = "{call "
                                + OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL
                                + ".FIDE_OBTENER_FACTURA_POR_ID_SP(?, ?)}";

                try (
                                Connection conexion = dataSource.getConnection();

                                CallableStatement procedimiento = conexion.prepareCall(sql)) {

                        procedimiento.setLong(
                                        1,
                                        idFactura);

                        procedimiento.registerOutParameter(
                                        2,
                                        Types.REF_CURSOR);

                        procedimiento.execute();

                        try (ResultSet rs = (ResultSet) procedimiento.getObject(2)) {

                                if (rs.next()) {

                                        return mapearFactura(rs);
                                }
                        }
                }

                return null;
        }

        /*
         * REGISTRAR NUEVA FACTURA
         *
         * DESCRIPCION:
         * SE CONSERVA EL METODO PARA
         * MANTENER COMPATIBILIDAD CON
         * LOS MODULOS EXISTENTES.
         *
         * ORACLE CONTROLA LAS RESTRICCIONES
         * DE INSERCION DIRECTA DE FACTURAS.
         *
         * LA GENERACION AUTOMATICA DEBE
         * REALIZARSE DESDE UNA PROFORMA.
         */
        public void insertar(Factura factura)
                        throws SQLException {

                String sql = "{call "
                                + OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL
                                + ".FIDE_INSERTAR_FACTURAS_SP(?, ?, ?, ?, ?, ?, ?, ?)}";

                try (
                                Connection conexion = dataSource.getConnection();

                                CallableStatement procedimiento = conexion.prepareCall(sql)) {

                        procedimiento.setDate(
                                        1,
                                        Date.valueOf(
                                                        factura.getFechaFactura()));

                        procedimiento.setString(
                                        2,
                                        factura.getHoraFactura());

                        procedimiento.setBigDecimal(
                                        3,
                                        factura.getSubtotal());

                        procedimiento.setBigDecimal(
                                        4,
                                        factura.getTotalDeducciones());

                        procedimiento.setBigDecimal(
                                        5,
                                        factura.getTotalImpuestos());

                        procedimiento.setBigDecimal(
                                        6,
                                        factura.getTotalFactura());

                        procedimiento.setLong(
                                        7,
                                        factura.getIdVenta());

                        procedimiento.setLong(
                                        8,
                                        factura.getIdEstado());

                        procedimiento.execute();
                }
        }

        /*
         * MODIFICAR FACTURA EXISTENTE
         *
         * DESCRIPCION:
         * EJECUTA EL PROCEDIMIENTO
         * ALMACENADO DE MODIFICACION.
         *
         * ORACLE VALIDA EL ESTADO
         * Y LAS RESTRICCIONES DE LA FACTURA.
         */
        public void modificar(Factura factura)
                        throws SQLException {

                String sql = "{call "
                                + OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL
                                + ".FIDE_MODIFICAR_FACTURAS_SP(?, ?, ?, ?, ?, ?, ?, ?, ?)}";

                try (
                                Connection conexion = dataSource.getConnection();

                                CallableStatement procedimiento = conexion.prepareCall(sql)) {

                        procedimiento.setLong(
                                        1,
                                        factura.getIdFactura());

                        procedimiento.setDate(
                                        2,
                                        Date.valueOf(
                                                        factura.getFechaFactura()));

                        procedimiento.setString(
                                        3,
                                        factura.getHoraFactura());

                        procedimiento.setBigDecimal(
                                        4,
                                        factura.getSubtotal());

                        procedimiento.setBigDecimal(
                                        5,
                                        factura.getTotalDeducciones());

                        procedimiento.setBigDecimal(
                                        6,
                                        factura.getTotalImpuestos());

                        procedimiento.setBigDecimal(
                                        7,
                                        factura.getTotalFactura());

                        procedimiento.setLong(
                                        8,
                                        factura.getIdVenta());

                        procedimiento.setLong(
                                        9,
                                        factura.getIdEstado());

                        procedimiento.execute();
                }
        }

        /*
         * ANULAR FACTURA
         *
         * DESCRIPCION:
         * EJECUTA LA ANULACION LOGICA
         * DE UNA FACTURA.
         *
         * ORACLE VALIDA QUE LA FACTURA
         * NO ESTE PAGADA NI CONTENGA
         * PAGOS ACTIVOS.
         *
         * ESTADO:
         * 84 - FACTURA ANULADA.
         */
        public void anular(Long idFactura)
                        throws SQLException {

                String sql = "{call "
                                + OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL
                                + ".FIDE_ANULAR_FACTURAS_SP(?)}";

                try (
                                Connection conexion = dataSource.getConnection();

                                CallableStatement procedimiento = conexion.prepareCall(sql)) {

                        procedimiento.setLong(
                                        1,
                                        idFactura);

                        procedimiento.execute();
                }
        }

        /*
         * GENERACION AUTOMATICA DE FACTURAS
         *
         * DESCRIPCION:
         * EJECUTA EL PROCEDIMIENTO ALMACENADO
         * ENCARGADO DE GENERAR UNA FACTURA
         * DESDE UNA PROFORMA APROBADA.
         *
         * EL PROCEDIMIENTO DE ORACLE GENERA:
         *
         * 1. LA VENTA.
         * 2. LOS DETALLES DE LA VENTA.
         * 3. LA FACTURA.
         * 4. LA ACTUALIZACION DE LA PROFORMA.
         *
         * ESTADOS:
         * 81 - COTIZACION FACTURADA.
         * 82 - FACTURA PENDIENTE.
         */
        public void generarDesdeProforma(Long idProforma)
                        throws SQLException {

                // VALIDAR IDENTIFICADOR DE LA PROFORMA
                if (idProforma == null || idProforma <= 0) {

                        throw new IllegalArgumentException(
                                        "Debe indicar una proforma valida.");
                }

                // CONFIGURAR PROCEDIMIENTO ALMACENADO
                String sql = "{call "
                                + OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL
                                + ".FIDE_GENERAR_FACTURA_PROFORMA_SP(?)}";

                try (
                                Connection conexion = dataSource.getConnection();

                                CallableStatement procedimiento = conexion.prepareCall(sql)) {

                        // ASIGNAR IDENTIFICADOR DE LA PROFORMA
                        procedimiento.setLong(
                                        1,
                                        idProforma);

                        // EJECUTAR GENERACION DE FACTURA
                        procedimiento.execute();
                }
        }
}
