package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.dto.CadastroRegistroTrabalhoRequest;
import br.gov.sp.cpma.api.dto.RegistroLancadoResponse;
import br.gov.sp.cpma.api.dto.RegistroTrabalhoResponse;
import br.gov.sp.cpma.api.dto.ResumoCumprimentoResponse;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.api.security.AdminAutenticado;
import br.gov.sp.cpma.domain.entity.AcaoAdministrativa;
import br.gov.sp.cpma.domain.entity.EventoAdministrativo;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.Pena;
import br.gov.sp.cpma.domain.entity.RegistroDeTrabalho;
import br.gov.sp.cpma.domain.repository.EventoAdministrativoRepository;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.RegistroDeTrabalhoRepository;
import br.gov.sp.cpma.domain.repository.UsuarioRepository;
import br.gov.sp.cpma.domain.util.CalculadoraExecucaoPenal;
import br.gov.sp.cpma.domain.util.Jornada;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class RegistroTrabalhoService {

    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final RegistroDeTrabalhoRepository registroRepository;
    private final PenaRepository penaRepository;
    private final UsuarioRepository usuarioRepository;
    private final InstituicaoRepository instituicaoRepository;
    private final EventoAdministrativoRepository eventoRepository;
    private final Clock relogio;

    public RegistroTrabalhoService(RegistroDeTrabalhoRepository registroRepository,
                                  PenaRepository penaRepository,
                                  UsuarioRepository usuarioRepository,
                                  InstituicaoRepository instituicaoRepository,
                                  EventoAdministrativoRepository eventoRepository,
                                  Clock relogio) {
        this.registroRepository = registroRepository;
        this.penaRepository = penaRepository;
        this.usuarioRepository = usuarioRepository;
        this.instituicaoRepository = instituicaoRepository;
        this.eventoRepository = eventoRepository;
        this.relogio = relogio;
    }

    /** Trava o apenado: dois lancamentos, ou um lancamento e uma edicao da pena, acontecem um por vez. */
    @Transactional
    public RegistroLancadoResponse registrar(CadastroRegistroTrabalhoRequest req) {
        usuarioRepository.findByPenaWithLock(req.getPenaId());
        Pena pena = penaRepository.findById(req.getPenaId())
                .orElseThrow(() -> new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND));

        Instituicao instituicao = instituicaoDaPena(req.getInstituicaoId(), pena);

        Jornada jornada = new Jornada(horario(req.getHorarioInicio()), horario(req.getHorarioAlmoco()),
                horario(req.getHorarioVolta()), horario(req.getHorarioSaida()));
        validarData(req.getDataTrabalho(), pena);
        // Em qualquer pena do apenado: a mesma hora nao conta duas vezes, e o limite do dia soma todas.
        List<RegistroDeTrabalho> doMesmoDia = registroRepository
                .findByPena_Usuario_IdUsuarioAndDataTrabalho(pena.getUsuario().getIdUsuario(), req.getDataTrabalho());
        validarJornada(jornada, pena, req.getDataTrabalho(), doMesmoDia);
        recusarSePenaCumprida(pena, req.getDataTrabalho());

        RegistroDeTrabalho reg = new RegistroDeTrabalho();
        reg.setPena(pena);
        reg.setInstituicao(instituicao);
        reg.setDataTrabalho(req.getDataTrabalho());
        reg.setMinutosCumpridos(jornada.minutos());
        reg.setAtividades(req.getAtividades());
        reg.setHorarioInicio(jornada.inicio());
        reg.setHorarioAlmoco(jornada.almoco());
        reg.setHorarioVolta(jornada.volta());
        reg.setHorarioSaida(jornada.saida());

        RegistroDeTrabalho salvo = registroRepository.save(reg);
        return new RegistroLancadoResponse(salvo, avisoDoDia(jornada, req.getDataTrabalho(), doMesmoDia));
    }

    /** Passar de 8 h no dia nao impede o lancamento: so avisa quem lancou. */
    private static String avisoDoDia(Jornada jornada, LocalDate data, List<RegistroDeTrabalho> doMesmoDia) {
        int minutos = jornada.minutos() + doMesmoDia.stream().mapToInt(RegistroDeTrabalho::getMinutosCumpridos).sum();
        if (!CalculadoraExecucaoPenal.excedeLimiteDiarioLep(minutos / 60.0)) {
            return null;
        }
        String total = minutos / 60 + "h" + (minutos % 60 == 0 ? "" : String.format("%02d", minutos % 60));
        return "Em " + DIA.format(data) + " o apenado ficou com " + total
                + " de trabalho, acima de 8h no dia, somando todas as penas. Se foi engano, exclua o registro na ficha do apenado.";
    }

    /** Sem informar, vale a principal; informada, tem de ser a principal ou uma das vinculadas. */
    private Instituicao instituicaoDaPena(Long id, Pena pena) {
        Instituicao principal = pena.getInstituicaoPrincipal();
        if (id == null || id.equals(principal.getIdInstituicao())) {
            return principal;
        }
        return pena.getInstituicoesVinculadas().stream()
                .filter(i -> id.equals(i.getIdInstituicao()))
                .findFirst()
                .orElseThrow(() -> instituicaoRepository.existsById(id)
                        ? recusa("INSTITUICAO_FORA_DA_PENA", "Esta instituicao nao faz parte da pena. Para usa-la, altere a instituicao no cadastro da pena.",
                                HttpStatus.UNPROCESSABLE_ENTITY)
                        : recusa("INSTITUICAO_NOT_FOUND", "Instituicao nao encontrada", HttpStatus.NOT_FOUND));
    }

    /** Apaga um registro lancado errado e guarda quem apagou e o que havia nele. Para corrigir, lanca-se de novo. */
    @Transactional
    public void excluir(Long id, AdminAutenticado admin) {
        RegistroDeTrabalho reg = registroRepository.findByIdWithLock(id)
                .orElseThrow(() -> recusa("REGISTRO_NOT_FOUND", "Registro de trabalho nao encontrado", HttpStatus.NOT_FOUND));
        Pena pena = reg.getPena();

        eventoRepository.save(new EventoAdministrativo(relogio.instant(), AcaoAdministrativa.REGISTRO_TRABALHO_EXCLUIDO,
                admin.id(), admin.nome(), pena.getUsuario() != null ? pena.getUsuario().getIdUsuario() : null,
                pena.getIdPena(), descricao(reg)));
        registroRepository.delete(reg);
    }

    private static String descricao(RegistroDeTrabalho reg) {
        Instituicao instituicao = reg.getInstituicao();
        return "Registro " + reg.getIdRegistro() + " de " + DIA.format(reg.getDataTrabalho())
                + ": entrada " + ouTraco(reg.getHorarioInicio()) + ", almoco " + ouTraco(reg.getHorarioAlmoco())
                + ", volta " + ouTraco(reg.getHorarioVolta()) + ", saida " + ouTraco(reg.getHorarioSaida())
                + "; " + reg.getMinutosCumpridos() + " minutos"
                + "; instituicao: " + ouTraco(instituicao != null ? instituicao.getNome() : null)
                + "; atividades: " + ouTraco(reg.getAtividades())
                + "; lancado em " + reg.getCriadoEm();
    }

    private static String ouTraco(Object valor) {
        return valor == null ? "-" : valor.toString();
    }

    @Transactional(readOnly = true)
    public List<RegistroTrabalhoResponse> listarPorPena(Long penaId) {
        if (!penaRepository.existsById(penaId)) {
            throw new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND);
        }
        return registroRepository.findByPena_IdPenaOrderByDataTrabalhoDesc(penaId)
                .stream()
                .map(RegistroTrabalhoResponse::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RegistroTrabalhoResponse> listarPorPenaEMes(Long penaId, int ano, int mes) {
        if (mes < 1 || mes > 12 || ano < 1900 || ano > 9999) {
            throw new DomainException("INVALID_PARAMETER", "Mes ou ano invalido.", HttpStatus.BAD_REQUEST);
        }
        if (!penaRepository.existsById(penaId)) {
            throw new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND);
        }
        LocalDate inicio = LocalDate.of(ano, mes, 1);
        LocalDate fim = inicio.withDayOfMonth(inicio.lengthOfMonth());
        return registroRepository.findByPena_IdPenaAndDataTrabalhoBetweenOrderByDataTrabalhoAsc(penaId, inicio, fim)
                .stream()
                .map(RegistroTrabalhoResponse::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResumoCumprimentoResponse obterResumo(Long penaId) {
        Pena pena = penaRepository.findById(penaId)
                .orElseThrow(() -> new DomainException("PENA_NOT_FOUND", "Pena nao encontrada", HttpStatus.NOT_FOUND));

        long minutosCumpridos = registroRepository.somarMinutosCumpridosPorPena(penaId);
        Long usuarioId = pena.getUsuario() != null ? pena.getUsuario().getIdUsuario() : null;
        String usuarioNome = pena.getUsuario() != null ? pena.getUsuario().getNome() : "";

        return new ResumoCumprimentoResponse(pena.getIdPena(), usuarioId, usuarioNome, pena.getHorasTotais(), minutosCumpridos);
    }

    private void validarData(LocalDate data, Pena pena) {
        if (data.isAfter(LocalDate.now(relogio))) {
            throw recusa("DATA_FUTURA", "A data de trabalho " + DIA.format(data) + " ainda nao chegou.", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (pena.getDataInicio() != null && data.isBefore(pena.getDataInicio())) {
            throw recusa("DATA_ANTERIOR_A_PENA", "A data de trabalho " + DIA.format(data) + " e anterior ao inicio da pena ("
                    + DIA.format(pena.getDataInicio()) + ").", HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    private void validarJornada(Jornada jornada, Pena pena, LocalDate data, List<RegistroDeTrabalho> doMesmoDia) {
        if (!jornada.emOrdem()) {
            throw recusa("HORARIOS_FORA_DE_ORDEM", "Horarios fora de ordem em " + DIA.format(data)
                    + ": use entrada, almoco, volta e saida em sequencia.", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (jornada.almocoIncompleto()) {
            throw recusa("ALMOCO_INCOMPLETO", "Em " + DIA.format(data) + " ha almoco sem volta ou volta sem almoco. Informe os dois, "
                    + "ou deixe os dois em branco para um turno continuo.", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        if (jornada.minutos() == 0) {
            throw recusa("JORNADA_SEM_HORAS", "Informe a entrada e a saida de ao menos um turno em " + DIA.format(data) + ".",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        doMesmoDia.stream()
                .filter(r -> r.jornada().sobrepoe(jornada))
                .findFirst()
                .ifPresent(r -> {
                    boolean mesmaPena = r.getPena().getIdPena().equals(pena.getIdPena());
                    throw recusa("JORNADA_SOBREPOSTA", "Ja existe registro em " + DIA.format(data)
                            + (mesmaPena ? "" : ", em outra pena deste apenado (" + r.getPena().getTipoPena() + "),")
                            + " que coincide com estes horarios.", HttpStatus.CONFLICT);
                });
    }

    /**
     * A jornada que completa a pena entra inteira, mesmo passando do total; as seguintes sao recusadas (B55).
     * Fica depois das outras conferencias: reenviar a que completou responde que ela ja existe.
     */
    private void recusarSePenaCumprida(Pena pena, LocalDate data) {
        if (CalculadoraExecucaoPenal.penaCumprida(pena.getHorasTotais(), registroRepository.somarMinutosCumpridosPorPena(pena.getIdPena()))) {
            throw recusa("PENA_CONCLUIDA", "Esta pena ja foi cumprida (" + pena.getHorasTotais() + "h). O registro de " + DIA.format(data)
                    + " nao foi lancado. Se alguma jornada foi lancada errado, exclua o registro na ficha do apenado.", HttpStatus.CONFLICT);
        }
    }

    private static DomainException recusa(String codigo, String mensagem, HttpStatus status) {
        return new DomainException(codigo, mensagem, status);
    }

    // Os horarios ja chegam validados pelo CadastroRegistroTrabalhoRequest (so HH:mm, FormatoHorario.REGEX_JORNADA).
    private static LocalTime horario(String valor) {
        return valor == null || valor.isBlank() ? null : LocalTime.parse(valor.trim());
    }
}
