package cloud.changlu.agentforge.desktop.modules.session.domain;

public class SessionListReq {
    private String aid;
    private Integer limit;

    /** 分页偏移；配合 limit 使用，缺省按 0 处理。 */
    private Integer offset;

    public String getAid() {
        return aid;
    }

    public void setAid(String aid) {
        this.aid = aid;
    }

    public Integer getLimit() {
        return limit;
    }

    public void setLimit(Integer limit) {
        this.limit = limit;
    }

    public Integer getOffset() {
        return offset;
    }

    public void setOffset(Integer offset) {
        this.offset = offset;
    }
}
