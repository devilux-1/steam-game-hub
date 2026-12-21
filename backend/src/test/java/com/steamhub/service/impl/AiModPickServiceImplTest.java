package com.steamhub.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.steamhub.common.BizException;
import com.steamhub.config.NexusProperties;
import com.steamhub.entity.DTO.AiModPickAnswerDTO;
import com.steamhub.entity.PO.Game;
import com.steamhub.entity.PO.GameAlias;
import com.steamhub.entity.VO.AiModPickItemVO;
import com.steamhub.entity.VO.AiModPickVO;
import com.steamhub.entity.VO.NexusModVO;
import com.steamhub.mapper.GameAliasMapper;
import com.steamhub.mapper.GameMapper;
import com.steamhub.service.NexusModService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.builder.MapperBuilderAssistant;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AI 找 Mod 服务单元测试：覆盖游戏定位、AI 结果校验、关键词降级与无数据分支，不访问真实模型和数据库。
 */
class AiModPickServiceImplTest {

    private GameMapper gameMapper;
    private GameAliasMapper gameAliasMapper;
    private NexusModService nexusModService;
    private NexusProperties nexusProperties;
    private AiModPickAssistant assistant;

    /**
     * 为每个测试创建独立的 Mock 依赖与默认启用真实数据的 Nexus 配置。
     */
    @BeforeEach
    void setUp() {
        // LambdaQueryWrapper 在脱离 MyBatis 容器时需要实体元数据缓存才能解析列名
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "game"), Game.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, "game_alias"), GameAlias.class);
        gameMapper = mock(GameMapper.class);
        gameAliasMapper = mock(GameAliasMapper.class);
        nexusModService = mock(NexusModService.class);
        assistant = mock(AiModPickAssistant.class);
        nexusProperties = new NexusProperties();
        nexusProperties.setKey("nexus-test-key");
        nexusProperties.setMock(false);
    }

    @Test
    void pickDirectlyJumpsWhenAiSelectsSingleMod() {
        Game eldenRing = game(1L, "艾尔登法环", "ELDEN RING");
        stubCatalog(List.of(eldenRing), List.of());
        List<NexusModVO> candidates = List.of(
                mod(510, "Honest Merchant", "诚实商人", "A merchant that sells items", "卖东西的商人", "https://www.nexusmods.com/eldenring/mods/510"),
                mod(511, "Seamless Co-op", "无缝联机", "Play together", "联机游玩", "https://www.nexusmods.com/eldenring/mods/511"));
        stubCandidates(1L, candidates);
        when(assistant.choose(eq("艾尔登法环中诚实商人的mod"), eq("艾尔登法环"), same(candidates)))
                .thenReturn(List.of(aiPick(510, "名称和用途都与诚实商人的需求吻合")));

        AiModPickVO result = serviceWithKey("test-key").pick("  艾尔登法环中诚实商人的mod  ");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(result.getGameId()).isEqualTo(1L);
        assertThat(result.getGameName()).isEqualTo("艾尔登法环");
        assertThat(result.isAiUsed()).isTrue();
        assertThat(result.isDegraded()).isFalse();
        assertThat(result.getMessage()).contains("诚实商人");
        assertThat(result.getPicks()).hasSize(1);
        AiModPickItemVO pick = result.getPicks().get(0);
        assertThat(pick.getModId()).isEqualTo(510);
        assertThat(pick.getName()).isEqualTo("Honest Merchant");
        assertThat(pick.getNameCn()).isEqualTo("诚实商人");
        assertThat(pick.getSummaryCn()).isEqualTo("卖东西的商人");
        assertThat(pick.getModUrl()).isEqualTo("https://www.nexusmods.com/eldenring/mods/510");
        assertThat(pick.getReason()).isEqualTo("名称和用途都与诚实商人的需求吻合");
    }

    @Test
    void pickReturnsChoicesWhenAiSelectsMultipleMods() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        List<NexusModVO> candidates = List.of(
                mod(1, "Mod A", "模组甲", "a", "甲", "u1"),
                mod(2, "Mod B", "模组乙", "b", "乙", "u2"),
                mod(3, "Mod C", "模组丙", "c", "丙", "u3"));
        stubCandidates(1L, candidates);
        when(assistant.choose(any(), any(), any())).thenReturn(List.of(aiPick(2, "更贴合需求"), aiPick(1, "也可以")));

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 提升体验mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(2, 1);
        assertThat(result.isAiUsed()).isTrue();
        assertThat(result.isDegraded()).isFalse();
        assertThat(result.getMessage()).contains("2 条");
    }

    @Test
    void pickFiltersInvalidDuplicatesAndCapsAtThree() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        List<NexusModVO> candidates = List.of(
                mod(101, "Mod A", "甲", "a", "甲", "u1"),
                mod(102, "Mod B", "乙", "b", "乙", "u2"),
                mod(103, "Mod C", "丙", "c", "丙", "u3"),
                mod(104, "Mod D", "丁", "d", "丁", "u4"));
        stubCandidates(1L, candidates);
        when(assistant.choose(any(), any(), any())).thenReturn(Arrays.asList(
                aiPick(999, "不在候选里"),
                null,
                aiPick(101, "甲"),
                aiPick(101, "重复"),
                aiPick(102, "乙"),
                aiPick(103, "丙"),
                aiPick(104, "丁")));

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 想要更好的体验mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(101, 102, 103);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getReason).containsExactly("甲", "乙", "丙");
    }

    @Test
    void pickSanitizesAndTruncatesAiReason() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(mod(1, "HDT", "高清材质", "a", "a", "u1")));
        String longReason = "  提升\n画质   的 Mod" + "很长".repeat(40) + "  ";
        when(assistant.choose(any(), any(), any())).thenReturn(List.of(aiPick(1, longReason), aiPick(2, "   ")));

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 画质mod");

        assertThat(result.getPicks()).hasSize(1);
        String reason = result.getPicks().get(0).getReason();
        assertThat(reason).doesNotContain("\n");
        assertThat(reason).startsWith("提升 画质 的 Mod");
        assertThat(reason).hasSizeLessThanOrEqualTo(60);
        assertThat(reason).endsWith("…");
    }

    @Test
    void pickBlankReasonFallsBackToGenericText() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(mod(1, "HDT", "高清材质", "a", "a", "u1")));
        when(assistant.choose(any(), any(), any())).thenReturn(List.of(aiPick(1, "   ")));

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 画质mod");

        assertThat(result.getPicks()).extracting(AiModPickItemVO::getReason).containsExactly("与你的需求相关");
    }

    @Test
    void pickNoMatchWithoutKeywordFallbackWhenAiExplicitlyReturnsEmpty() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        List<NexusModVO> candidates = List.of(mod(510, "Honest Merchant", "诚实商人", "a", "a", "u1"));
        stubCandidates(1L, candidates);
        when(assistant.choose(any(), any(), any())).thenReturn(List.of());

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NO_MATCH);
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.getGameId()).isEqualTo(1L);
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isFalse();
        assertThat(result.getMessage()).contains("没有找到");
        verify(assistant).choose(eq("艾尔登法环 诚实商人mod"), eq("艾尔登法环"), same(candidates));
    }

    @Test
    void pickFallsBackToKeywordMatchingWhenAiFails() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        List<NexusModVO> candidates = List.of(
                mod(201, "Honest Merchant", "诚实商人", "a", "a", "u1"),
                mod(202, "Seamless Co-op", "无缝联机", "b", "b", "u2"));
        stubCandidates(1L, candidates);
        when(assistant.choose(any(), any(), any())).thenReturn(null);

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环中诚实商人的mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(result.getGameId()).isEqualTo(1L);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(201);
        assertThat(result.getPicks().get(0).getReason()).contains("关键词");
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isTrue();
        assertThat(result.getMessage()).contains("按 Mod 名称");
    }

    @Test
    void pickSkipsModelWhenApiKeyBlankAndUsesKeywordMatching() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(mod(201, "Honest Merchant", "诚实商人", "a", "a", "u1")));

        AiModPickVO result = serviceWithKey("   ").pick("艾尔登法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(result.isDegraded()).isTrue();
        assertThat(result.isAiUsed()).isFalse();
        verifyNoInteractions(assistant);
    }

    @Test
    void pickKeywordFallbackMultipleMatchesReturnsChoices() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(
                mod(1, "HDT", "画质增强", "a", "a", "u1"),
                mod(2, "Shader", "画质插件", "b", "b", "u2"),
                mod(3, "Coop", "无缝联机", "c", "c", "u3")));
        when(assistant.choose(any(), any(), any())).thenReturn(null);

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 画质mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(1, 2);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getReason).allMatch(reason -> reason.contains("关键词"));
        assertThat(result.isDegraded()).isTrue();
    }

    @Test
    void pickKeywordFallbackNoMatchReturnsNoMatch() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(mod(1, "Honest Merchant", "诚实商人", "a", "a", "u1")));
        when(assistant.choose(any(), any(), any())).thenReturn(null);

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 自动钓鱼mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NO_MATCH);
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isTrue();
        assertThat(result.getMessage()).contains("没有找到名称");
    }

    @Test
    void pickInvalidAiPicksFallBackToKeywordMatching() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(mod(301, "Honest Merchant", "诚实商人", "a", "a", "u1")));
        when(assistant.choose(any(), any(), any())).thenReturn(Arrays.asList(aiPick(999, "不存在"), null));

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(301);
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isTrue();
    }

    @Test
    void pickGameOnlyReturnsHotChoicesWithoutCallingAi() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        List<NexusModVO> candidates = List.of(
                mod(1, "Mod A", "甲", "a", "a", "u1"),
                mod(2, "Mod B", "乙", "b", "b", "u2"),
                mod(3, "Mod C", "丙", "c", "c", "u3"),
                mod(4, "Mod D", "丁", "d", "d", "u4"));
        stubCandidates(1L, candidates);

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(1, 2, 3);
        assertThat(result.getPicks().get(0).getReason()).contains("热门 Mod");
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isFalse();
        assertThat(result.getMessage()).contains("没提到具体要求");
        verifyNoInteractions(assistant);
    }

    @Test
    void pickGameWithOnlyFillerWordsReturnsHotChoices() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        stubCandidates(1L, List.of(mod(1, "Mod A", "甲", "a", "a", "u1")));

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环的mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getPicks()).hasSize(1);
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isFalse();
        verifyNoInteractions(assistant);
    }

    @Test
    void pickResolvesAliasAndEnglishNameCaseInsensitively() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of(alias(1L, "老头环")));
        stubCandidates(1L, List.of(mod(1, "Honest Merchant", "诚实商人", "a", "a", "u1")));
        when(assistant.choose(any(), any(), any())).thenReturn(List.of(aiPick(1, "相关")));

        AiModPickVO aliasResult = serviceWithKey("test-key").pick("老头环里找诚实商人mod");
        AiModPickVO englishResult = serviceWithKey("test-key").pick("elden ring honest merchant mod");

        assertThat(aliasResult.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(aliasResult.getGameName()).isEqualTo("艾尔登法环");
        assertThat(englishResult.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(englishResult.getGameId()).isEqualTo(1L);
        verify(assistant).choose(eq("elden ring honest merchant mod"), eq("艾尔登法环"), any());
    }

    @Test
    void pickPrefersLongestMatchingGameName() {
        Game shorter = game(1L, "黑暗之魂", "DARK SOULS");
        Game longer = game(2L, "黑暗之魂3", "DARK SOULS III");
        stubCatalog(List.of(shorter, longer), List.of());
        stubCandidates(2L, List.of(mod(1, "HDT", "画质增强", "a", "a", "u1")));
        when(assistant.choose(any(), eq("黑暗之魂3"), any())).thenReturn(List.of(aiPick(1, "相关")));

        AiModPickVO result = serviceWithKey("test-key").pick("黑暗之魂3画质mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(result.getGameId()).isEqualTo(2L);
        verify(nexusModService).listByGame(2L, 20);
    }

    @Test
    void pickAmbiguousGameNameReturnsNeedGameWithOptions() {
        stubCatalog(List.of(
                game(1L, "艾尔登法环", "ELDEN RING"),
                game(2L, "黑暗之魂", "DARK SOULS")), List.of(alias(1L, "法环"), alias(2L, "法环")));

        AiModPickVO result = serviceWithKey("test-key").pick("法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NEED_GAME);
        assertThat(result.getGameId()).isNull();
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.getGameOptions()).extracting(option -> option.getId()).containsExactly(1L, 2L);
        assertThat(result.getMessage()).contains("多款游戏");
        verifyNoInteractions(nexusModService, assistant);
    }

    @Test
    void pickUnknownGameReturnsNeedGame() {
        stubCatalog(List.of(game(1L, "星露谷物语", "Stardew Valley")), List.of());

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NEED_GAME);
        assertThat(result.getGameId()).isNull();
        assertThat(result.getGameOptions()).isEmpty();
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.getMessage()).contains("没有认出");
        verifyNoInteractions(nexusModService, assistant);
    }

    @Test
    void pickDemoModeReturnsNoMatchWithoutCallingModelOrNexus() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        nexusProperties.setKey("");

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NO_MATCH);
        assertThat(result.getGameId()).isEqualTo(1L);
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isFalse();
        assertThat(result.getMessage()).contains("还没同步真实数据");
        verifyNoInteractions(nexusModService, assistant);
    }

    @Test
    void pickNoCachedModsReturnsNoMatchWithoutCallingModel() {
        stubCatalog(List.of(game(1L, "艾尔登法环", "ELDEN RING")), List.of());
        when(nexusModService.listByGame(1L, 20)).thenReturn(List.of());

        AiModPickVO result = serviceWithKey("test-key").pick("艾尔登法环 诚实商人mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NO_MATCH);
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.isDegraded()).isFalse();
        assertThat(result.getMessage()).contains("暂时没有已同步");
        verifyNoInteractions(assistant);
    }

    @Test
    void pickFuzzyMatchesShortenedGameNameSilentHill() {
        stubCatalog(List.of(
                game(1L, "艾尔登法环", "ELDEN RING"),
                game(90L, "寂静岭2 重制版", "Silent Hill 2")), List.of());
        List<NexusModVO> candidates = List.of(
                mod(24, "Ultra Plus", "最佳性能与画质", "a", "a", "u1"),
                mod(98, "Angela Face Change", "安吉拉面部修改", "b", "b", "u2"));
        stubCandidates(90L, candidates);

        AiModPickVO result = serviceWithKey("test-key").pick("寂静岭mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getGameId()).isEqualTo(90L);
        assertThat(result.getGameName()).isEqualTo("寂静岭2 重制版");
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(24, 98);
        assertThat(result.getPicks().get(0).getReason()).contains("热门 Mod");
        assertThat(result.isAiUsed()).isFalse();
        assertThat(result.isDegraded()).isFalse();
        verifyNoInteractions(assistant);
    }

    @Test
    void pickFuzzyPrefersLongerFragmentForWarhammer3() {
        stubCatalog(List.of(
                game(171L, "战锤40K：星际战士2", "Warhammer 40,000: Space Marine 2"),
                game(157L, "全面战争：战锤3", "Total War: Warhammer III")), List.of());
        stubCandidates(157L, List.of(mod(22, "Total Warmaidens III", "全面战争少女 III", "a", "a", "u1")));

        AiModPickVO result = serviceWithKey("test-key").pick("战锤3mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getGameId()).isEqualTo(157L);
        assertThat(result.getGameName()).isEqualTo("全面战争：战锤3");
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(22);
        assertThat(result.isAiUsed()).isFalse();
        verify(nexusModService).listByGame(157L, 20);
        verifyNoInteractions(assistant);
    }

    @Test
    void pickFuzzyShortNameStillExtractsModRequirement() {
        stubCatalog(List.of(game(90L, "寂静岭2 重制版", "Silent Hill 2")), List.of());
        List<NexusModVO> candidates = List.of(mod(24, "Ultra Plus", "最佳画质", "a", "a", "u1"));
        stubCandidates(90L, candidates);
        when(assistant.choose(eq("寂静岭 画质mod"), eq("寂静岭2 重制版"), same(candidates)))
                .thenReturn(List.of(aiPick(24, "画质优化")));

        AiModPickVO result = serviceWithKey("test-key").pick("寂静岭 画质mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_DIRECT);
        assertThat(result.getGameId()).isEqualTo(90L);
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(24);
        assertThat(result.isAiUsed()).isTrue();
        assertThat(result.isDegraded()).isFalse();
        verify(assistant).choose(eq("寂静岭 画质mod"), eq("寂静岭2 重制版"), same(candidates));
    }

    @Test
    void pickFuzzyAmbiguousGameNameReturnsOptions() {
        stubCatalog(List.of(
                game(157L, "全面战争：战锤3", "Total War: Warhammer III"),
                game(171L, "战锤40K：星际战士2", "Warhammer 40,000: Space Marine 2")), List.of());

        AiModPickVO result = serviceWithKey("test-key").pick("战锤mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_NEED_GAME);
        assertThat(result.getGameId()).isNull();
        assertThat(result.getPicks()).isEmpty();
        assertThat(result.getGameOptions()).extracting(option -> option.getId()).containsExactly(157L, 171L);
        assertThat(result.getMessage()).contains("多款游戏");
        verifyNoInteractions(nexusModService, assistant);
    }

    @Test
    void pickFuzzyMatchesEnglishShortName() {
        stubCatalog(List.of(game(90L, "寂静岭2 重制版", "Silent Hill 2")), List.of());
        stubCandidates(90L, List.of(mod(24, "Ultra Plus", "最佳画质", "a", "a", "u1")));

        AiModPickVO result = serviceWithKey("test-key").pick("Silent Hill mod");

        assertThat(result.getStatus()).isEqualTo(AiModPickVO.STATUS_CHOICES);
        assertThat(result.getGameId()).isEqualTo(90L);
        assertThat(result.getGameName()).isEqualTo("寂静岭2 重制版");
        assertThat(result.getPicks()).extracting(AiModPickItemVO::getModId).containsExactly(24);
        assertThat(result.isAiUsed()).isFalse();
        verifyNoInteractions(assistant);
    }

    @Test
    void pickBlankQueryIsRejected() {
        assertThatThrownBy(() -> serviceWithKey("test-key").pick("   "))
                .isInstanceOf(BizException.class)
                .hasMessage("问题不能为空");
        verifyNoInteractions(gameMapper, gameAliasMapper, nexusModService, assistant);
    }

    /**
     * 构造使用指定 DeepSeek Key 的待测服务。
     *
     * @param apiKey DeepSeek API Key，可为空白
     * @return 待测服务实例
     */
    private AiModPickServiceImpl serviceWithKey(String apiKey) {
        return new AiModPickServiceImpl(gameMapper, gameAliasMapper, nexusModService, nexusProperties, assistant, apiKey);
    }

    /**
     * 模拟数据库返回全部游戏与别名。
     *
     * @param games   游戏列表，非空
     * @param aliases 别名列表，可为空列表
     */
    private void stubCatalog(List<Game> games, List<GameAlias> aliases) {
        when(gameMapper.selectList(any())).thenReturn(games);
        when(gameAliasMapper.selectList(any())).thenReturn(aliases);
    }

    /**
     * 模拟按游戏查询 Nexus 候选缓存。
     *
     * @param gameId     游戏 ID，非空
     * @param candidates 候选列表，非空
     */
    private void stubCandidates(Long gameId, List<NexusModVO> candidates) {
        when(nexusModService.listByGame(eq(gameId), eq(20))).thenReturn(candidates);
    }

    /**
     * 构造游戏测试数据。
     *
     * @param id     游戏 ID
     * @param nameCn 中文名，可空
     * @param nameEn 英文名，可空
     * @return 游戏对象
     */
    private static Game game(Long id, String nameCn, String nameEn) {
        Game game = new Game();
        game.setId(id);
        game.setNameCn(nameCn);
        game.setNameEn(nameEn);
        return game;
    }

    /**
     * 构造别名测试数据。
     *
     * @param gameId 游戏 ID
     * @param alias  别名，非空
     * @return 别名对象
     */
    private static GameAlias alias(Long gameId, String alias) {
        GameAlias po = new GameAlias();
        po.setGameId(gameId);
        po.setAlias(alias);
        return po;
    }

    /**
     * 构造 Nexus 候选测试数据。
     *
     * @param modId     Nexus modId
     * @param name      英文名
     * @param nameCn    中文名，可空
     * @param summary   英文简介
     * @param summaryCn 中文简介，可空
     * @param modUrl    详情页地址
     * @return 候选视图
     */
    private static NexusModVO mod(int modId, String name, String nameCn, String summary, String summaryCn, String modUrl) {
        NexusModVO vo = new NexusModVO();
        vo.setModId(modId);
        vo.setName(name);
        vo.setNameCn(nameCn);
        vo.setSummary(summary);
        vo.setSummaryCn(summaryCn);
        vo.setAuthor("tester");
        vo.setEndorsements(10);
        vo.setDownloads(100L);
        vo.setModUrl(modUrl);
        return vo;
    }

    /**
     * 构造模型返回的单条选择结果。
     *
     * @param modId  模型给出的 modId
     * @param reason 模型给出的推荐理由
     * @return 模型选择结果
     */
    private static AiModPickAnswerDTO.Pick aiPick(int modId, String reason) {
        AiModPickAnswerDTO.Pick pick = new AiModPickAnswerDTO.Pick();
        pick.setModId(modId);
        pick.setReason(reason);
        return pick;
    }
}
