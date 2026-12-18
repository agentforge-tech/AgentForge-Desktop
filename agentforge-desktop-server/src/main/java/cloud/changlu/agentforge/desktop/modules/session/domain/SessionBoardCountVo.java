package cloud.changlu.agentforge.desktop.modules.session.domain;

/** 任务看板的真实状态计数（不随分页/筛选变化）。 */
public class SessionBoardCountVo {
    private int running;
    private int waiting;
    private int done;

    public SessionBoardCountVo() {}

    public SessionBoardCountVo(int running, int waiting, int done) {
        this.running = running;
        this.waiting = waiting;
        this.done = done;
    }

    public int getRunning() {
        return running;
    }

    public void setRunning(int running) {
        this.running = running;
    }

    public int getWaiting() {
        return waiting;
    }

    public void setWaiting(int waiting) {
        this.waiting = waiting;
    }

    public int getDone() {
        return done;
    }

    public void setDone(int done) {
        this.done = done;
    }
}
