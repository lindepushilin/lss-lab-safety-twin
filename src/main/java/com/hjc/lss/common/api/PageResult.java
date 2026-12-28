package com.hjc.lss.common.api;

import com.baomidou.mybatisplus.core.metadata.IPage;
import java.util.List;

/**
 * 分页返回结构。
 *
 * <p>列表页统一每页 20 条（SRS 4.4（1）），由前端传入 pageNo / pageSize；
 * service 层用 MyBatis-Plus 的 {@link IPage} 完成物理分页，此处只做视图对象转换。</p>
 *
 * @param <T> 行数据类型
 */
public class PageResult<T> {

    private long total;
    private long pageNo;
    private long pageSize;
    private List<T> list;

    public PageResult() {
    }

    public PageResult(long total, long pageNo, long pageSize, List<T> list) {
        this.total = total;
        this.pageNo = pageNo;
        this.pageSize = pageSize;
        this.list = list;
    }

    /** 由 MyBatis-Plus 分页对象转换，避免 controller 直接依赖持久层类型 */
    public static <T> PageResult<T> of(IPage<T> page) {
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), page.getRecords());
    }

    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public long getPageNo() {
        return pageNo;
    }

    public void setPageNo(long pageNo) {
        this.pageNo = pageNo;
    }

    public long getPageSize() {
        return pageSize;
    }

    public void setPageSize(long pageSize) {
        this.pageSize = pageSize;
    }

    public List<T> getList() {
        return list;
    }

    public void setList(List<T> list) {
        this.list = list;
    }
}
