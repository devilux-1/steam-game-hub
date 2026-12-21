package com.steamhub.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.steamhub.common.BizException;
import com.steamhub.common.ErrorCode;
import com.steamhub.config.NexusProperties;
import com.steamhub.entity.DTO.AiModPickAnswerDTO;
import com.steamhub.entity.PO.Game;
import com.steamhub.entity.PO.GameAlias;
import com.steamhub.entity.VO.AiModPickItemVO;
import com.steamhub.entity.VO.AiModPickVO;
import com.steamhub.entity.VO.GameOptionVO;
import com.steamhub.entity.VO.NexusModVO;
import com.steamhub.mapper.GameAliasMapper;
import com.steamhub.mapper.GameMapper;
import com.steamhub.service.AiModPickService;
import com.steamhub.service.NexusModService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * AI 找 Mod 的核心流程：本地识别游戏与候选、AI 从真实候选中挑选、不可用时按名称关键词兜底。
 * 每次请求最多一次模型调用，模型只产出 modId 与理由，其它展示字段全部回查服务端候选记录。
 */
@Slf4j
@Service
public class AiModPickServiceImpl implements AiModPickService {

    /** 候选池上限，与详情页 Nexus 每日精选请求的条数保持一致，保证被选中的 Mod 能在详情页出现 */
    private static final int CANDIDATE_LIMIT = 20;

    /** 单次最多返回给用户的候选条数 */
    private static final int MAX_PICKS = 3;

    /** 歧义游戏名最多列出的可选项数 */
    private static final int GAME_OPTION_LIMIT = 5;

    /** 参与游戏名匹配与关键词匹配的最短归一化长度，避免单字造成大量误命中 */
    private static final int MIN_TOKEN_LENGTH = 2;

    /** 推荐理由最大字符数，服务端负责截断模型输出 */
    private static final int MAX_REASON_LENGTH = 60;

    /** 归一化时去掉空白、标点和符号，只保留字母、数字与汉字 */
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{N}]");

    /** 常见口语填充词，按长度倒序移除以避免「mods」被先删成「s」这类残留 */
    private static final List<String> FILLER_WORDS = Stream.of(
                    "有没有", "有什么", "推荐一下", "帮我找", "帮我挑", "帮我选", "帮我推荐", "帮我", "帮忙",
                    "介绍一下", "介绍", "推荐", "哪些", "哪个", "什么", "好用", "好玩的", "好玩", "一个", "一款",
                    "一下", "适合", "能用的", "可以用的", "可以用", "能用", "下载", "搜索", "查找", "想找",
                    "想要", "我要", "我想", "需要", "请问", "mods", "mod", "模组",
                    "的", "了", "吗", "呢", "吧", "啊", "呀", "哦", "嘛", "请")
            .sorted(Comparator.comparingInt(String::length).reversed())
            .toList();

    /** 游戏表访问接口，用于加载识别游戏名与别名所需的全部条目 */
    private final GameMapper gameMapper;

    /** 别名表访问接口，支持「老头环」这类俗称定位游戏 */
    private final GameAliasMapper gameAliasMapper;

    /** Nexus 精选查询服务，复用与详情页一致的排序与数据来源 */
    private final NexusModService nexusModService;

    /** Nexus 配置，用于判断是否处于演示数据模式 */
    private final NexusProperties nexusProperties;

    /** 模型协作者，单次调用失败返回 null */
    private final AiModPickAssistant aiModPickAssistant;

    /** DeepSeek API Key，为空时跳过模型直接走关键词兜底 */
    private final String apiKey;

    /**
     * 构造 AI 找 Mod 服务。
     *
     * @param gameMapper          游戏表访问接口，非空
     * @param gameAliasMapper     别名表访问接口，非空
     * @param nexusModService     Nexus 精选查询服务，非空
     * @param nexusProperties     Nexus 配置，非空
     * @param aiModPickAssistant  模型协作者，非空
     * @param apiKey              DeepSeek API Key，可为空（为空时不调用模型）
     */
    public AiModPickServiceImpl(GameMapper gameMapper,
                                GameAliasMapper gameAliasMapper,
                                NexusModService nexusModService,
                                NexusProperties nexusProperties,
                                AiModPickAssistant aiModPickAssistant,
                                @Value("${spring.ai.deepseek.api-key:}") String apiKey) {
        this.gameMapper = gameMapper;
        this.gameAliasMapper = gameAliasMapper;
        this.nexusModService = nexusModService;
        this.nexusProperties = nexusProperties;
        this.aiModPickAssistant = aiModPickAssistant;
        this.apiKey = apiKey;
    }

    /**
     * 按一句带游戏名的自然语言问题挑选至多 3 条 Mod。
     *
     * @param query 用户问题，非空，最长 100 字，需包含游戏名或别名
     * @return 结果视图；找不到游戏、无缓存或无匹配时也返回结果对象
     * @throws BizException 问题为空白时（错误码 400）
     */
    @Override
    public AiModPickVO pick(String query) {
        String rawQuery = query == null ? "" : query.trim();
        if (rawQuery.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "问题不能为空");
        }
        String normalizedQuery = normalize(rawQuery);
        List<Game> games = loadGames();
        Map<Long, Set<String>> tokensByGame = loadNameTokens(games);
        GameMatch match = matchGame(normalizedQuery, games, tokensByGame);
        if (match.game() == null && !match.ambiguousGames().isEmpty()) {
            return needGame("匹配到多款游戏，请补充更完整的游戏名后再试。", match.ambiguousGames());
        }
        if (match.game() == null) {
            return needGame("没有认出你想找哪款游戏，请带上完整游戏名或别名，例如：艾尔登法环 诚实商人 Mod", List.of());
        }

        Game game = match.game();
        String gameName = displayName(game);
        if (nexusProperties.isDemoMode()) {
            // 演示模式下的 Mod 只是占位数据，不能拿来当作真实推荐展示给用户
            return noMatch(game, gameName, "《" + gameName + "》的 Nexus Mod 还没同步真实数据，暂时没法帮你挑选；稍后再来试试，或先进游戏页看看其它资源。", false);
        }
        List<NexusModVO> candidates = nexusModService.listByGame(game.getId(), CANDIDATE_LIMIT);
        if (candidates == null || candidates.isEmpty()) {
            return noMatch(game, gameName, "《" + gameName + "》暂时没有已同步的 Nexus Mod，可以稍后再试，或先进游戏页看看其它资源。", false);
        }

        String remainder = normalizedQuery.replace(match.token(), "");
        String requirement = stripFillers(remainder);
        boolean hasRequirement = requirement.length() >= MIN_TOKEN_LENGTH;
        if (!hasRequirement) {
            return hotChoices(game, gameName, candidates);
        }
        if (!hasAiKey()) {
            return keywordFallback(game, gameName, requirement, candidates);
        }

        List<AiModPickAnswerDTO.Pick> rawPicks = aiModPickAssistant.choose(rawQuery, gameName, candidates);
        if (rawPicks == null) {
            return keywordFallback(game, gameName, requirement, candidates);
        }
        List<AiModPickItemVO> picks = validateAiPicks(rawPicks, candidates);
        if (picks.isEmpty() && !rawPicks.isEmpty()) {
            // 模型给了条目但全部不在候选内或格式无效，视为调用失败后走关键词兜底
            log.warn("AI 选 Mod 返回的候选全部无效 gameId={} 返回条数={}", game.getId(), rawPicks.size());
            return keywordFallback(game, gameName, requirement, candidates);
        }
        if (picks.isEmpty()) {
            return noMatch(game, gameName,
                    "在《" + gameName + "》的 Nexus 热门 Mod 里没有找到和你的需求匹配的条目。目前只检索站内已同步的热门 Mod，可以换个说法，或去游戏页看看全部 Mod。", false);
        }

        AiModPickVO vo = baseResult(game, gameName);
        vo.setPicks(picks);
        vo.setAiUsed(true);
        if (picks.size() == 1) {
            vo.setStatus(AiModPickVO.STATUS_DIRECT);
            vo.setMessage("已在《" + gameName + "》中为你定位到「" + pickDisplayName(picks.get(0)) + "」。");
        } else {
            vo.setStatus(AiModPickVO.STATUS_CHOICES);
            vo.setMessage("在《" + gameName + "》中为你找到 " + picks.size() + " 条相关 Mod，选一条去游戏页看看。");
        }
        return vo;
    }

    /**
     * 加载识别游戏所需的全部游戏，按 ID 升序保证歧义选项顺序稳定。
     *
     * @return 游戏列表；没有数据时返回空列表
     */
    private List<Game> loadGames() {
        List<Game> games = gameMapper.selectList(new LambdaQueryWrapper<Game>()
                .select(Game::getId, Game::getNameCn, Game::getNameEn)
                .orderByAsc(Game::getId));
        return games == null ? List.of() : games;
    }

    /**
     * 为每款游戏整理归一化后的名称与别名词，供本地最长片段匹配使用。
     *
     * @param games 全部游戏，非空
     * @return 游戏 ID 到去重词集合的映射；无可用词的游戏不在映射中
     */
    private Map<Long, Set<String>> loadNameTokens(List<Game> games) {
        Map<Long, Set<String>> tokensByGame = new LinkedHashMap<>();
        for (Game game : games) {
            if (game == null || game.getId() == null) {
                continue;
            }
            Set<String> tokens = new LinkedHashSet<>();
            addToken(tokens, game.getNameCn());
            addToken(tokens, game.getNameEn());
            tokensByGame.put(game.getId(), tokens);
        }
        if (tokensByGame.isEmpty()) {
            return tokensByGame;
        }
        List<GameAlias> aliases = gameAliasMapper.selectList(new LambdaQueryWrapper<GameAlias>()
                .select(GameAlias::getGameId, GameAlias::getAlias));
        if (aliases == null) {
            return tokensByGame;
        }
        for (GameAlias alias : aliases) {
            if (alias != null && alias.getGameId() != null && tokensByGame.containsKey(alias.getGameId())) {
                addToken(tokensByGame.get(alias.getGameId()), alias.getAlias());
            }
        }
        return tokensByGame;
    }

    /**
     * 把单个名称归一化后加入词集合，过短或空白的词直接忽略。
     *
     * @param tokens 目标词集合，非空
     * @param raw    原始名称或别名，可空
     */
    private void addToken(Set<String> tokens, String raw) {
        String token = normalize(raw);
        if (token.length() >= MIN_TOKEN_LENGTH) {
            tokens.add(token);
        }
    }

    /**
     * 定位问题中的游戏：先按完整名称/别名精确包含匹配，未命中时再用问题片段对游戏名做模糊包含匹配。
     *
     * @param normalizedQuery 归一化后的问题，非空
     * @param games           全部游戏，非空
     * @param tokensByGame    游戏 ID 到名称/别名词的映射，非空
     * @return 匹配结果；未命中时 game 与候选都为空，歧义时 game 为空而 ambiguousGames 多于一个
     */
    private GameMatch matchGame(String normalizedQuery, List<Game> games, Map<Long, Set<String>> tokensByGame) {
        GameMatch exact = matchExactGameName(normalizedQuery, games, tokensByGame);
        if (exact.game() != null || !exact.ambiguousGames().isEmpty()) {
            return exact;
        }
        return matchFuzzyGameName(normalizedQuery, games, tokensByGame);
    }

    /**
     * 在问题中寻找出现的最长完整游戏名/别名片段来定位游戏。
     *
     * @param normalizedQuery 归一化后的问题，非空
     * @param games           全部游戏，非空
     * @param tokensByGame    游戏 ID 到名称/别名词的映射，非空
     * @return 匹配结果；未命中时 game 与候选都为空，歧义时 game 为空而 ambiguousGames 多于一个
     */
    private GameMatch matchExactGameName(String normalizedQuery, List<Game> games, Map<Long, Set<String>> tokensByGame) {
        int bestLength = 0;
        String bestToken = null;
        Map<Long, Game> bestGames = new LinkedHashMap<>();
        for (Game game : games) {
            if (game == null || game.getId() == null) {
                continue;
            }
            for (String token : tokensByGame.getOrDefault(game.getId(), Set.of())) {
                if (!normalizedQuery.contains(token)) {
                    continue;
                }
                if (token.length() > bestLength) {
                    bestLength = token.length();
                    bestToken = token;
                    bestGames.clear();
                    bestGames.put(game.getId(), game);
                } else if (token.length() == bestLength) {
                    bestGames.putIfAbsent(game.getId(), game);
                }
            }
        }
        if (bestGames.isEmpty()) {
            return new GameMatch(null, null, List.of());
        }
        if (bestGames.size() > 1) {
            return new GameMatch(null, null, new ArrayList<>(bestGames.values()));
        }
        return new GameMatch(bestGames.values().iterator().next(), bestToken, List.of());
    }

    /**
     * 用户只说了游戏简称或写漏了部分名称时，用去掉口语填充词后的问题对每条游戏名/别名做模糊包含匹配。
     * 例如「寂静岭mod」命中「寂静岭2 重制版」，「战锤3mod」命中「全面战争：战锤3」。
     * 每款游戏取与问题的最长公共片段作为相关度，全局最长者唯一时直接定位，并列最长时交给用户选择。
     *
     * @param normalizedQuery 归一化后的问题，非空
     * @param games           全部游戏，非空
     * @param tokensByGame    游戏 ID 到名称/别名词的映射，非空
     * @return 模糊匹配结果；没有长度达标的公共片段时 game 与候选都为空，并列最长时 ambiguousGames 多于一个
     */
    private GameMatch matchFuzzyGameName(String normalizedQuery, List<Game> games, Map<Long, Set<String>> tokensByGame) {
        String cleanedQuery = stripFillers(normalizedQuery);
        if (cleanedQuery.length() < MIN_TOKEN_LENGTH) {
            return new GameMatch(null, null, List.of());
        }
        int bestLength = 0;
        String bestFragment = null;
        Map<Long, Game> bestGames = new LinkedHashMap<>();
        for (Game game : games) {
            if (game == null || game.getId() == null) {
                continue;
            }
            String gameFragment = null;
            int gameFragmentLength = 0;
            for (String token : tokensByGame.getOrDefault(game.getId(), Set.of())) {
                String common = longestCommonSubstring(cleanedQuery, token);
                if (common.length() > gameFragmentLength) {
                    gameFragment = common;
                    gameFragmentLength = common.length();
                }
            }
            if (gameFragmentLength < MIN_TOKEN_LENGTH) {
                continue;
            }
            if (gameFragmentLength > bestLength) {
                bestLength = gameFragmentLength;
                bestFragment = gameFragment;
                bestGames.clear();
                bestGames.put(game.getId(), game);
            } else if (gameFragmentLength == bestLength) {
                bestGames.putIfAbsent(game.getId(), game);
            }
        }
        if (bestGames.isEmpty()) {
            return new GameMatch(null, null, List.of());
        }
        if (bestGames.size() > 1) {
            return new GameMatch(null, null, new ArrayList<>(bestGames.values()));
        }
        return new GameMatch(bestGames.values().iterator().next(), bestFragment, List.of());
    }

    /**
     * 求两个归一化字符串的最长公共连续片段，用于判断用户输入的简称与游戏名有多贴近。
     * 动态规划只保留上一行与当前行，时间复杂度 O(a.length * b.length)，空间 O(b.length)。
     *
     * @param a 已归一化的问题片段，非空
     * @param b 已归一化的游戏名或别名，非空
     * @return 最长公共连续片段；没有公共字符时返回空串
     */
    private String longestCommonSubstring(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int bestLength = 0;
        int bestEndInA = 0;
        for (int i = 1; i <= a.length(); i++) {
            int[] current = new int[b.length() + 1];
            char currentChar = a.charAt(i - 1);
            for (int j = 1; j <= b.length(); j++) {
                if (currentChar == b.charAt(j - 1)) {
                    current[j] = previous[j - 1] + 1;
                    if (current[j] > bestLength) {
                        bestLength = current[j];
                        bestEndInA = i;
                    }
                }
            }
            previous = current;
        }
        return a.substring(bestEndInA - bestLength, bestEndInA);
    }

    /**
     * 没提具体要求时返回按热度排列的前三条候选，不调用模型。
     *
     * @param game       已定位游戏，非空
     * @param gameName   游戏展示名，非空
     * @param candidates 已按热度排序的候选，非空
     * @return CHOICES 结果
     */
    private AiModPickVO hotChoices(Game game, String gameName, List<NexusModVO> candidates) {
        AiModPickVO vo = baseResult(game, gameName);
        vo.setStatus(AiModPickVO.STATUS_CHOICES);
        vo.setMessage("没提到具体要求，先看看《" + gameName + "》的热门 Mod。");
        vo.setPicks(collectPicks(candidates, "《" + gameName + "》的热门 Mod"));
        return vo;
    }

    /**
     * 校验并裁剪模型输出：只保留候选池内的真实 modId，去重后最多三条。
     *
     * @param rawPicks   模型返回的原始选择，非空
     * @param candidates 候选池，非空
     * @return 回填了真实 Mod 字段的候选列表，可能为空
     */
    private List<AiModPickItemVO> validateAiPicks(List<AiModPickAnswerDTO.Pick> rawPicks, List<NexusModVO> candidates) {
        Map<Integer, NexusModVO> byId = new HashMap<>();
        for (NexusModVO candidate : candidates) {
            if (candidate != null && candidate.getModId() != null) {
                byId.putIfAbsent(candidate.getModId(), candidate);
            }
        }
        List<AiModPickItemVO> picks = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (AiModPickAnswerDTO.Pick rawPick : rawPicks) {
            if (rawPick == null || rawPick.getModId() == null || !seen.add(rawPick.getModId())) {
                continue;
            }
            NexusModVO mod = byId.get(rawPick.getModId());
            if (mod == null) {
                continue;
            }
            picks.add(toPick(mod, sanitizeReason(rawPick.getReason())));
            if (picks.size() >= MAX_PICKS) {
                break;
            }
        }
        return picks;
    }

    /**
     * 清洗模型给出的推荐理由，避免换行、超长或空理由直接展示。
     *
     * @param reason 模型原始理由，可空
     * @return 单行且不超过最大长度的理由；为空时返回通用文案
     */
    private String sanitizeReason(String reason) {
        if (reason == null) {
            return "与你的需求相关";
        }
        String clean = reason.replaceAll("\\s+", " ").trim();
        if (clean.isEmpty()) {
            return "与你的需求相关";
        }
        return clean.length() <= MAX_REASON_LENGTH ? clean : clean.substring(0, MAX_REASON_LENGTH - 1) + "…";
    }

    /**
     * AI 不可用或调用失败时，按 Mod 名称/中文名做规范化包含匹配。
     *
     * @param game       已定位游戏，非空
     * @param gameName   游戏展示名，非空
     * @param requirement 去掉游戏名和填充词后的需求词，非空且长度不少于 2
     * @param candidates 候选池，非空
     * @return DIRECT / CHOICES / NO_MATCH 结果，degraded 恒为 true，aiUsed 恒为 false
     */
    private AiModPickVO keywordFallback(Game game, String gameName, String requirement, List<NexusModVO> candidates) {
        List<KeywordHit> hits = new ArrayList<>();
        for (int index = 0; index < candidates.size(); index++) {
            NexusModVO mod = candidates.get(index);
            if (mod == null) {
                continue;
            }
            int score = matchScore(requirement, mod);
            if (score > 0) {
                hits.add(new KeywordHit(index, score, mod));
            }
        }
        hits.sort(Comparator.comparingInt(KeywordHit::score).reversed().thenComparingInt(KeywordHit::order));
        if (hits.isEmpty()) {
            return noMatch(game, gameName,
                    "没有找到名称与你需求匹配的 Mod。目前只检索站内已同步的 Nexus 热门 Mod，可以换个说法，或直接去游戏页看看全部热门 Mod。",
                    true);
        }
        List<AiModPickItemVO> picks = hits.stream()
                .limit(MAX_PICKS)
                .map(hit -> toPick(hit.mod(), "Mod 名称与你找的关键词匹配"))
                .toList();
        AiModPickVO vo = baseResult(game, gameName);
        vo.setPicks(new ArrayList<>(picks));
        vo.setDegraded(true);
        if (picks.size() == 1) {
            vo.setStatus(AiModPickVO.STATUS_DIRECT);
            vo.setMessage("已在《" + gameName + "》中按 Mod 名称为你定位到「" + pickDisplayName(picks.get(0)) + "」。");
        } else {
            vo.setStatus(AiModPickVO.STATUS_CHOICES);
            vo.setMessage("在《" + gameName + "》中按 Mod 名称找到 " + picks.size() + " 条相关结果，选一条去游戏页看看。");
        }
        log.debug("AI 选 Mod 使用关键词兜底 gameId={} 需求词={} 命中={} 条", game.getId(), requirement, hits.size());
        return vo;
    }

    /**
     * 计算候选名称与需求词的匹配分数：精确相等优先，其次需求包含名称，最后名称包含需求。
     *
     * @param requirement 归一化后的需求词，非空
     * @param mod         候选 Mod，非空
     * @return 匹配分数；名称未命中或过短时返回 0
     */
    private int matchScore(String requirement, NexusModVO mod) {
        int score = 0;
        for (String rawName : new String[]{mod.getNameCn(), mod.getName()}) {
            String token = normalize(rawName);
            if (token.length() < MIN_TOKEN_LENGTH) {
                continue;
            }
            if (token.equals(requirement)) {
                score = Math.max(score, 100 + token.length());
            } else if (requirement.contains(token)) {
                score = Math.max(score, 50 + token.length());
            } else if (token.contains(requirement)) {
                score = Math.max(score, 30 + requirement.length());
            }
        }
        return score;
    }

    /**
     * 把一段归一化文本中的常见口语填充词去掉，只剩对 Mod 的具体要求。
     *
     * @param text 已归一化文本，非空
     * @return 去掉填充词后的文本，可能为空串
     */
    private String stripFillers(String text) {
        String result = text;
        for (String filler : FILLER_WORDS) {
            if (result.contains(filler)) {
                result = result.replace(filler, "");
            }
        }
        return result;
    }

    /**
     * 按热度顺序取前三条候选，附带统一理由。
     *
     * @param candidates 候选池，非空
     * @param reason     统一推荐理由，非空
     * @return 最多三条候选视图
     */
    private List<AiModPickItemVO> collectPicks(List<NexusModVO> candidates, String reason) {
        List<AiModPickItemVO> picks = new ArrayList<>();
        for (NexusModVO candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            picks.add(toPick(candidate, reason));
            if (picks.size() >= MAX_PICKS) {
                break;
            }
        }
        return picks;
    }

    /**
     * 把真实的 Nexus 候选记录转换为带理由的候选视图，展示字段全部来自服务端缓存。
     *
     * @param mod    候选记录，非空
     * @param reason 推荐理由，非空
     * @return 候选视图
     */
    private AiModPickItemVO toPick(NexusModVO mod, String reason) {
        AiModPickItemVO vo = new AiModPickItemVO();
        vo.setModId(mod.getModId());
        vo.setName(mod.getName());
        vo.setNameCn(mod.getNameCn());
        vo.setAuthor(mod.getAuthor());
        vo.setEndorsements(mod.getEndorsements());
        vo.setDownloads(mod.getDownloads());
        vo.setSummary(mod.getSummary());
        vo.setSummaryCn(mod.getSummaryCn());
        vo.setModUrl(mod.getModUrl());
        vo.setSyncedAt(mod.getSyncedAt());
        vo.setReason(reason);
        return vo;
    }

    /**
     * 组装带有游戏定位与空候选数组的基础结果。
     *
     * @param game     已定位游戏，非空
     * @param gameName 游戏展示名，非空
     * @return 基础结果对象
     */
    private AiModPickVO baseResult(Game game, String gameName) {
        AiModPickVO vo = new AiModPickVO();
        vo.setGameId(game.getId());
        vo.setGameName(gameName);
        vo.setPicks(new ArrayList<>());
        vo.setGameOptions(new ArrayList<>());
        return vo;
    }

    /**
     * 组装已定位游戏但没有结果的结果对象。
     *
     * @param game     已定位游戏，非空
     * @param gameName 游戏展示名，非空
     * @param message  面向用户的说明，非空
     * @param degraded 是否因 AI 不可用而走关键词兜底且未命中
     * @return NO_MATCH 结果
     */
    private AiModPickVO noMatch(Game game, String gameName, String message, boolean degraded) {
        AiModPickVO vo = baseResult(game, gameName);
        vo.setStatus(AiModPickVO.STATUS_NO_MATCH);
        vo.setMessage(message);
        vo.setDegraded(degraded);
        return vo;
    }

    /**
     * 组装需要用户补充或确认游戏名的结果对象。
     *
     * @param message 面向用户的说明，非空
     * @param options 可选的歧义游戏列表，可为空
     * @return NEED_GAME 结果
     */
    private AiModPickVO needGame(String message, List<Game> options) {
        AiModPickVO vo = new AiModPickVO();
        vo.setStatus(AiModPickVO.STATUS_NEED_GAME);
        vo.setMessage(message);
        List<GameOptionVO> gameOptions = new ArrayList<>();
        for (Game game : options) {
            if (game == null || game.getId() == null || gameOptions.size() >= GAME_OPTION_LIMIT) {
                continue;
            }
            GameOptionVO option = new GameOptionVO();
            option.setId(game.getId());
            option.setNameCn(game.getNameCn());
            option.setNameEn(game.getNameEn());
            gameOptions.add(option);
        }
        vo.setGameOptions(gameOptions);
        vo.setPicks(new ArrayList<>());
        return vo;
    }

    /**
     * 取游戏展示名：中文名优先，其次英文名，都为空时用 ID 兜底。
     *
     * @param game 游戏记录，非空
     * @return 非空展示名
     */
    private String displayName(Game game) {
        if (hasText(game.getNameCn())) {
            return game.getNameCn().trim();
        }
        if (hasText(game.getNameEn())) {
            return game.getNameEn().trim();
        }
        return "游戏 #" + game.getId();
    }

    /**
     * 取候选 Mod 的展示名：中文标题优先，其次英文标题，最后用 modId 兜底。
     *
     * @param pick 候选视图，非空
     * @return 非空展示名
     */
    private String pickDisplayName(AiModPickItemVO pick) {
        if (hasText(pick.getNameCn())) {
            return pick.getNameCn().trim();
        }
        if (hasText(pick.getName())) {
            return pick.getName().trim();
        }
        return "Mod #" + pick.getModId();
    }

    /**
     * 判断文本是否非空且含非空白字符。
     *
     * @param text 待判断文本，可空
     * @return 非空且不是纯空白时为 true
     */
    private boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    /**
     * 判断是否配置了可用于选 Mod 的模型 Key。
     *
     * @return Key 非空白时为 true
     */
    private boolean hasAiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    /**
     * 对文本做 NFKC 归一、转小写并去掉空白与标点，供名称匹配使用。
     *
     * @param text 原始文本，可空
     * @return 归一化文本；入参为空时返回空串
     */
    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        String nfkc = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return NON_WORD.matcher(nfkc).replaceAll("");
    }

    /**
     * 游戏匹配结果：普通命中时 game 与 token 非空；歧义时 game 为空而列表多于一个。
     */
    private record GameMatch(Game game, String token, List<Game> ambiguousGames) {
    }

    /**
     * 关键词兜底命中项：order 保留热度顺序，score 越大越相关。
     */
    private record KeywordHit(int order, int score, NexusModVO mod) {
    }
}
