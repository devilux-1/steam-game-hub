package com.steamhub.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.steamhub.entity.PO.UserLibrary;
import com.steamhub.entity.VO.LibrarySummaryVO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户游戏库表数据访问接口。
 */
public interface UserLibraryMapper extends BaseMapper<UserLibrary> {

    /**
     * 在数据库内汇总指定用户的游戏库统计，避免把用户全部库记录读回内存再累加。
     *
     * @param userId 用户主键，非空
     * @return 统计对象，始终返回一行；用户没有库记录时计数与时长均为 0、同步时间为 null
     */
    @Select("SELECT COUNT(*) AS totalGames, "
            + "COALESCE(SUM(playtime_forever), 0) AS totalMinutes, "
            + "COALESCE(SUM(playtime_2weeks), 0) AS twoWeeksMinutes, "
            + "COALESCE(SUM(CASE WHEN game_id IS NOT NULL THEN 1 ELSE 0 END), 0) AS matchedGames, "
            + "MAX(synced_at) AS lastSyncedAt "
            + "FROM user_library WHERE user_id = #{userId}")
    LibrarySummaryVO selectSummary(@Param("userId") Long userId);

    /**
     * 单条 INSERT 批量写入游戏库记录，减少逐行插入的数据库往返次数。
     *
     * @param rows 待写入的库记录，非空且调用方保证按批次大小分批
     * @return 实际插入行数
     */
    @Insert("<script>"
            + "INSERT INTO user_library (user_id, appid, title, playtime_forever, playtime_2weeks, "
            + "last_played_at, game_id, synced_at) VALUES "
            + "<foreach collection='rows' item='row' separator=','>"
            + "(#{row.userId}, #{row.appid}, #{row.title}, #{row.playtimeForever}, #{row.playtime2weeks}, "
            + "#{row.lastPlayedAt}, #{row.gameId}, #{row.syncedAt})"
            + "</foreach>"
            + "</script>")
    int insertBatch(@Param("rows") List<UserLibrary> rows);
}
