package br.gov.sp.cpma.domain.service;

import br.gov.sp.cpma.api.dto.*;
import br.gov.sp.cpma.api.exception.DomainException;
import br.gov.sp.cpma.domain.entity.DisponibilidadeInstituicao;
import br.gov.sp.cpma.domain.entity.Instituicao;
import br.gov.sp.cpma.domain.entity.TipoInstituicao;
import br.gov.sp.cpma.domain.repository.DisponibilidadeInstituicaoRepository;
import br.gov.sp.cpma.domain.repository.InstituicaoRepository;
import br.gov.sp.cpma.domain.repository.PenaRepository;
import br.gov.sp.cpma.domain.repository.TipoInstituicaoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class InstituicaoService {

    private final InstituicaoRepository instituicaoRepository;
    private final TipoInstituicaoRepository tipoInstituicaoRepository;
    private final DisponibilidadeInstituicaoRepository disponibilidadeRepository;
    private final PenaRepository penaRepository;

    public InstituicaoService(InstituicaoRepository instituicaoRepository,
                              TipoInstituicaoRepository tipoInstituicaoRepository,
                              DisponibilidadeInstituicaoRepository disponibilidadeRepository,
                              PenaRepository penaRepository) {
        this.instituicaoRepository = instituicaoRepository;
        this.tipoInstituicaoRepository = tipoInstituicaoRepository;
        this.disponibilidadeRepository = disponibilidadeRepository;
        this.penaRepository = penaRepository;
    }

    @Transactional
    public InstituicaoResponse cadastrar(CadastroInstituicaoRequest req) {
        TipoInstituicao tipo = buscarTipo(req.getTipoId());
        recusarSeRepetida(req, 0L);
        Instituicao inst = new Instituicao();
        aplicarDados(inst, req, tipo);
        Instituicao salva = instituicaoRepository.save(inst);
        return resposta(salva, gravarDisponibilidades(salva, req.getDisponibilidades()));
    }

    @Transactional
    public InstituicaoResponse atualizar(Long id, CadastroInstituicaoRequest req) {
        Instituicao inst = buscar(id);
        TipoInstituicao tipo = buscarTipo(req.getTipoId());
        recusarSeRepetida(req, id);
        aplicarDados(inst, req, tipo);
        Instituicao salva = instituicaoRepository.save(inst);
        // Lista nula mantem os horarios gravados; lista informada (mesmo vazia) os substitui (B64).
        if (req.getDisponibilidades() == null) {
            return comDisponibilidades(salva);
        }
        disponibilidadeRepository.deleteByInstituicao_IdInstituicao(salva.getIdInstituicao());
        return resposta(salva, gravarDisponibilidades(salva, req.getDisponibilidades()));
    }

    @Transactional
    public void excluir(Long id) {
        Instituicao inst = buscar(id);
        if (penaRepository.existsByInstituicaoPrincipal_IdInstituicao(id)
                || penaRepository.existsByInstituicoesVinculadas_IdInstituicao(id)) {
            throw new DomainException("INSTITUICAO_IN_USE",
                    "Nao e possivel excluir instituicao vinculada a penas cadastradas.",
                    HttpStatus.CONFLICT);
        }
        disponibilidadeRepository.deleteByInstituicao_IdInstituicao(id);
        instituicaoRepository.delete(inst);
    }

    @Transactional(readOnly = true)
    public List<InstituicaoResponse> listarTodos() {
        return instituicaoRepository.findByOrderByNomeAsc().stream()
                .map(this::comDisponibilidades)
                .toList();
    }

    @Transactional(readOnly = true)
    public InstituicaoResponse buscarPorId(Long id) {
        return comDisponibilidades(buscar(id));
    }

    /** Campos que cadastro e atualizacao copiam do pedido como vierem (inclusive nulos). */
    private static void aplicarDados(Instituicao inst, CadastroInstituicaoRequest req, TipoInstituicao tipo) {
        inst.setNome(req.getNome());
        inst.setEndereco(req.getEndereco());
        inst.setCidade(req.getCidade());
        inst.setUf(req.getUf());
        inst.setBairro(req.getBairro());
        inst.setCep(req.getCep());
        inst.setResponsavel(req.getResponsavel());
        inst.setTelefone(req.getTelefone());
        inst.setTipo(tipo);
    }

    /** Grava cada disponibilidade do pedido ligada a instituicao e devolve as do pedido (lista vazia se nenhuma). */
    private List<DisponibilidadeDTO> gravarDisponibilidades(Instituicao dona, List<DisponibilidadeDTO> pedidas) {
        if (pedidas == null) {
            return new ArrayList<>();
        }
        for (DisponibilidadeDTO d : pedidas) {
            DisponibilidadeInstituicao disp = new DisponibilidadeInstituicao();
            disp.setInstituicao(dona);
            disp.setDiaSemana(d.getDiaSemana());
            disp.setHoraInicio1(d.getHoraInicio1());
            disp.setHoraFim1(d.getHoraFim1());
            disp.setHoraInicio2(d.getHoraInicio2());
            disp.setHoraFim2(d.getHoraFim2());
            disponibilidadeRepository.save(disp);
        }
        return new ArrayList<>(pedidas);
    }

    private InstituicaoResponse comDisponibilidades(Instituicao inst) {
        List<DisponibilidadeDTO> disponibilidades = disponibilidadeRepository
                .findByInstituicao_IdInstituicao(inst.getIdInstituicao()).stream()
                .map(d -> new DisponibilidadeDTO(d.getDiaSemana(), d.getHoraInicio1(), d.getHoraFim1(), d.getHoraInicio2(), d.getHoraFim2()))
                .collect(Collectors.toCollection(ArrayList::new));
        return resposta(inst, disponibilidades);
    }

    private static InstituicaoResponse resposta(Instituicao inst, List<DisponibilidadeDTO> disponibilidades) {
        InstituicaoResponse res = new InstituicaoResponse(inst);
        res.setDisponibilidades(disponibilidades);
        return res;
    }

    /** Mesmo nome na mesma cidade e a mesma instituicao: um clique duplo nao cria outra (B65). */
    private void recusarSeRepetida(CadastroInstituicaoRequest req, Long id) {
        if (instituicaoRepository.existeOutraNaMesmaCidade(normalizado(req.getNome()), normalizado(req.getCidade()), id)) {
            throw new DomainException("INSTITUICAO_DUPLICADA",
                    "Ja existe uma instituicao com este nome nesta cidade. Edite a existente na lista.",
                    HttpStatus.CONFLICT);
        }
    }

    private static String normalizado(String texto) {
        return texto == null ? "" : texto.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private Instituicao buscar(Long id) {
        return instituicaoRepository.findById(id)
                .orElseThrow(() -> new DomainException("INSTITUICAO_NOT_FOUND", "Instituicao nao encontrada", HttpStatus.NOT_FOUND));
    }

    private TipoInstituicao buscarTipo(Long tipoId) {
        return tipoInstituicaoRepository.findById(tipoId)
                .orElseThrow(() -> new DomainException("TIPO_INSTITUICAO_NOT_FOUND", "Tipo de instituicao nao encontrado", HttpStatus.NOT_FOUND));
    }

    @Transactional
    public TipoInstituicaoResponse cadastrarTipo(CadastroTipoInstituicaoRequest req) {
        if (tipoInstituicaoRepository.existeTipoNormalizado(normalizado(req.tipo()))) {
            throw new DomainException("TIPO_INSTITUICAO_DUPLICADO",
                    "Ja existe o tipo de instituicao " + req.tipo().trim() + ".", HttpStatus.CONFLICT);
        }
        TipoInstituicao tipo = new TipoInstituicao();
        tipo.setTipo(req.tipo());
        TipoInstituicao salvo = tipoInstituicaoRepository.save(tipo);
        return new TipoInstituicaoResponse(salvo);
    }

    @Transactional(readOnly = true)
    public List<TipoInstituicaoResponse> listarTipos() {
        return tipoInstituicaoRepository.findAll().stream().map(TipoInstituicaoResponse::new).toList();
    }
}
