package com.rescatevial.chat;

import static com.rescatevial.chat.SoporteRepository.CACHE_ESCRITA;
import static com.rescatevial.chat.SoporteRepository.CACHE_LEIDA;
import static com.rescatevial.chat.SoporteRepository.ENTRADA;
import static com.rescatevial.chat.SoporteRepository.LLAMADAS;
import static com.rescatevial.chat.SoporteRepository.MILISEGUNDOS;
import static com.rescatevial.chat.SoporteRepository.REGLAS;
import static com.rescatevial.chat.SoporteRepository.SALIDA;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Estadísticas del consumo de Claude por el asistente de soporte, para "Acerca de": gasto, tokens, eficiencia,
 * impacto del bot de reglas (consultas resueltas sin IA) y evolución por día y por hora. Lo registra la propia
 * aplicación con el uso que devuelve cada respuesta de la API; la facturación oficial está en la consola de Anthropic.
 */
@Component
public class ConsumoIA {

    // Precios en USD por millón de tokens (Claude Opus 5.5). Escritura en caché = 1,25 × entrada.
    private static final double P_ENTRADA = 4.0;
    private static final double P_SALIDA = 20.0;
    private static final double P_CACHE_LEIDA = 0.20;
    private static final double P_CACHE_ESCRITA = 5.0;
    private static final int DIAS_GRAFICO = 14;
    private static final ZoneId ZONA = ZoneId.of("America/Costa_Rica");
    private static final Locale ES = Locale.forLanguageTag("es-CR");

    private final SoporteRepository repositorio;
    private final AsistenteIA asistente;
    private final String modelo;

    ConsumoIA(SoporteRepository repositorio, AsistenteIA asistente,
              @Value("${rescatevial.bot.ia.modelo:claude-opus-5-5}") String modelo) {
        this.repositorio = repositorio;
        this.asistente = asistente;
        this.modelo = modelo;
    }

    /** Una barra de un gráfico: etiqueta, detalle para el tooltip, cifras y altura relativa (0–100). */
    public record Barra(String etiqueta, String detalle, long respuestasIA, long reglas, long tokens, double costoUsd,
                        int altura, boolean pico) {}

    /** Un gráfico: sus barras y la barra de mayor gasto (null si no hubo gasto). */
    public record Grafico(List<Barra> barras, Barra pico) {}

    public record Resumen(String modelo, boolean activa, String desde,
                          long respuestasIA, long respuestasReglas, long entrada, long salida, long cacheLeida,
                          long cacheEscrita, double costoUsd, double costoHoy, double costo7Dias, double costo30Dias,
                          double proyeccionMes, double costoPorRespuesta, long tokensPorRespuesta,
                          double segundosPorRespuesta, int porcentajeCache, int porcentajeReglas, double ahorroUsd,
                          Grafico porDia, Grafico ultimas24Horas, Grafico horasDelDia, List<Barra> diasMayorConsumo) {
        public long total() { return entrada + salida + cacheLeida + cacheEscrita; }
        public boolean conDatos() { return respuestasIA + respuestasReglas > 0; }
    }

    public Resumen resumen() {
        SortedMap<String, long[]> porHora = repositorio.usoIAPorHora();
        LocalDateTime ahora = LocalDateTime.now(ZONA);
        LocalDate hoy = ahora.toLocalDate();

        long[] total = vacio();
        Map<String, long[]> porFecha = new TreeMap<>();
        long[][] porHoraDelDia = new long[24][];
        for (int h = 0; h < 24; h++) porHoraDelDia[h] = vacio();
        for (var registro : porHora.entrySet()) {
            long[] d = registro.getValue();
            sumar(total, d);
            sumar(porFecha.computeIfAbsent(registro.getKey().substring(0, 10), clave -> vacio()), d);
            sumar(porHoraDelDia[Integer.parseInt(registro.getKey().substring(11, 13))], d);
        }

        double costo = costo(total), costoHoy = 0, costo7 = 0, costo30 = 0;
        for (var registro : porFecha.entrySet()) {
            LocalDate fecha = LocalDate.parse(registro.getKey());
            double c = costo(registro.getValue());
            if (fecha.equals(hoy)) costoHoy += c;
            if (!fecha.isBefore(hoy.minusDays(6))) costo7 += c;
            if (!fecha.isBefore(hoy.minusDays(29))) costo30 += c;
        }

        // Últimos 14 días.
        List<Object[]> dias = new ArrayList<>();
        for (int i = DIAS_GRAFICO - 1; i >= 0; i--) {
            LocalDate fecha = hoy.minusDays(i);
            dias.add(new Object[] {diaCorto(fecha), fechaLarga(fecha), porFecha.getOrDefault(fecha.toString(), vacio())});
        }
        // Últimas 24 horas, hora por hora.
        List<Object[]> horas = new ArrayList<>();
        for (int i = 23; i >= 0; i--) {
            LocalDateTime hora = ahora.minusHours(i);
            String clave = hora.toString().substring(0, 13);
            horas.add(new Object[] {String.valueOf(hora.getHour()), fechaLarga(hora.toLocalDate()) + ", " + rango(hora.getHour()),
                    porHora.getOrDefault(clave, vacio())});
        }
        // Perfil por hora del día con todo el historial: muestra las horas de mayor consumo.
        List<Object[]> perfil = new ArrayList<>();
        for (int h = 0; h < 24; h++) perfil.add(new Object[] {String.valueOf(h), rango(h) + " (todo el historial)", porHoraDelDia[h]});

        // Días de mayor consumo (por gasto).
        List<Barra> mayores = porFecha.entrySet().stream()
                .filter(registro -> costo(registro.getValue()) > 0)
                .sorted(Comparator.comparingDouble((Map.Entry<String, long[]> registro) -> costo(registro.getValue())).reversed())
                .limit(5)
                .map(registro -> barra(fechaLarga(LocalDate.parse(registro.getKey())), "", registro.getValue(), 0, false))
                .toList();

        long ia = total[LLAMADAS];
        long reglas = total[REGLAS];
        long entradaTotal = total[ENTRADA] + total[CACHE_LEIDA] + total[CACHE_ESCRITA];
        double porRespuesta = ia > 0 ? costo / ia : 0;
        String desde = porFecha.isEmpty() ? null : fechaLarga(LocalDate.parse(porFecha.keySet().iterator().next()));
        return new Resumen(modelo, asistente.disponible(), desde, ia, reglas,
                total[ENTRADA], total[SALIDA], total[CACHE_LEIDA], total[CACHE_ESCRITA],
                costo, costoHoy, costo7, costo30, costo7 / 7 * 30, porRespuesta,
                ia > 0 ? (entradaTotal + total[SALIDA]) / ia : 0,
                ia > 0 ? total[MILISEGUNDOS] / 1000.0 / ia : 0,
                entradaTotal > 0 ? (int) Math.round(100.0 * total[CACHE_LEIDA] / entradaTotal) : 0,
                ia + reglas > 0 ? (int) Math.round(100.0 * reglas / (ia + reglas)) : 0,
                reglas * porRespuesta, grafico(dias), grafico(horas), grafico(perfil), mayores);
    }

    private static Grafico grafico(List<Object[]> puntos) {
        double maximo = puntos.stream().mapToDouble(p -> costo((long[]) p[2])).max().orElse(0);
        List<Barra> barras = new ArrayList<>();
        Barra pico = null;
        for (Object[] p : puntos) {
            long[] d = (long[]) p[2];
            boolean esPico = maximo > 0 && pico == null && costo(d) == maximo;
            Barra barra = barra((String) p[0], (String) p[1], d, maximo, esPico);
            if (esPico) pico = barra;
            barras.add(barra);
        }
        return new Grafico(barras, pico);
    }

    private static Barra barra(String etiqueta, String detalle, long[] d, double maximo, boolean pico) {
        double c = costo(d);
        int altura = maximo > 0 && c > 0 ? (int) Math.max(3, Math.round(c / maximo * 100)) : 0;
        return new Barra(etiqueta, detalle, d[LLAMADAS], d[REGLAS],
                d[ENTRADA] + d[SALIDA] + d[CACHE_LEIDA] + d[CACHE_ESCRITA], c, altura, pico);
    }

    private static long[] vacio() {
        return new long[REGLAS + 1];
    }

    private static void sumar(long[] destino, long[] d) {
        for (int i = 0; i < destino.length && i < d.length; i++) destino[i] += d[i];
    }

    private static double costo(long[] d) {
        return (d[ENTRADA] * P_ENTRADA + d[SALIDA] * P_SALIDA + d[CACHE_LEIDA] * P_CACHE_LEIDA
                + d[CACHE_ESCRITA] * P_CACHE_ESCRITA) / 1_000_000;
    }

    private static String diaCorto(LocalDate fecha) {
        String dia = fecha.getDayOfWeek().getDisplayName(TextStyle.SHORT, ES);
        return dia.substring(0, 1).toUpperCase(ES) + " " + fecha.getDayOfMonth();
    }

    private static String fechaLarga(LocalDate fecha) {
        String texto = fecha.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM yyyy", ES));
        return texto.substring(0, 1).toUpperCase(ES) + texto.substring(1);
    }

    private static String rango(int hora) {
        return String.format("%02d:00–%02d:59", hora, hora);
    }
}
