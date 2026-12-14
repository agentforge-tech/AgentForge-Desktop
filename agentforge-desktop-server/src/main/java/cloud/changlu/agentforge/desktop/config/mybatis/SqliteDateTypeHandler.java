package cloud.changlu.agentforge.desktop.config.mybatis;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * SQLite 的 {@link Date} 类型处理器。
 *
 * <p>调度模块（agentforge-service-schedule）的若干表（如 {@code schedule_task_shade.commit_time}、
 * {@code schedule_job.exec_start_time}）以 {@link Date} 映射，但 SQLite 列是 TEXT。sqlite-jdbc 的默认
 * {@code setTimestamp} 会把时间写成毫秒串（如 {@code 1797227330035}），随后用 {@code getTimestamp} 读回
 * 会报 {@code Error parsing time stamp}。
 *
 * <p>本处理器统一以 {@code yyyy-MM-dd HH:mm:ss} 文本读写；同时兼容历史毫秒串，保证旧数据可读。
 */
@MappedTypes(Date.class)
public class SqliteDateTypeHandler extends BaseTypeHandler<Date> {

    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE = ZoneId.systemDefault();

    @Override
    public void setNonNullParameter(
            PreparedStatement ps, int i, Date parameter, JdbcType jdbcType)
            throws SQLException {
        LocalDateTime value =
                LocalDateTime.ofInstant(Instant.ofEpochMilli(parameter.getTime()), ZONE);
        ps.setString(i, value.format(FORMATTER));
    }

    @Override
    public Date getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public Date getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public Date getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private static Date parse(String value) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return null;
        }
        // 兼容历史写入的毫秒时间戳。
        if (text.matches("\\d{10,}")) {
            try {
                return new Date(Long.parseLong(text));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        try {
            LocalDateTime dateTime = LocalDateTime.parse(text, FORMATTER);
            return Date.from(dateTime.atZone(ZONE).toInstant());
        } catch (RuntimeException e) {
            // SQLite 可能返回 ISO-8601（带 T）；做一次宽松回退。
            try {
                return Date.from(
                        LocalDateTime.parse(
                                        text.replace('T', ' '),
                                        FORMATTER)
                                .atZone(ZONE)
                                .toInstant());
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }
}
