package com.sparrow.scheduler.admin.core.wheel;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 时间轮槽
 * <p>
 * 存储该槽下的所有延时任务，使用双向链表实现，支持O(1)的增删操作。
 * 每个槽位对应时间轮的一个刻度，当指针指向该槽时，需要遍历执行所有到期任务。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Slf4j
public class TimeWheelSlot {

    /**
     * 槽位索引
     */
    private final int index;

    /**
     * 链表头节点
     */
    private TimerTask head;

    /**
     * 链表尾节点
     */
    private TimerTask tail;

    /**
     * 槽内任务数量
     */
    private int size;

    /**
     * 锁（保证并发安全）
     */
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * 创建槽位
     *
     * @param index 槽位索引
     */
    public TimeWheelSlot(int index) {
        this.index = index;
        this.head = null;
        this.tail = null;
        this.size = 0;
    }

    /**
     * 添加任务到槽位（O(1)操作）
     * 将新任务添加到链表尾部
     *
     * @param task 要添加的任务
     */
    public void addTask(TimerTask task) {
        if (task == null) {
            return;
        }
        lock.lock();
        try {
            task.setSlotIndex(index);
            if (head == null) {
                // 空链表，直接作为头节点
                head = task;
                tail = task;
                task.setNext(null);
                task.setPrev(null);
            } else {
                // 添加到尾部
                task.setPrev(tail);
                task.setNext(null);
                tail.setNext(task);
                tail = task;
            }
            size++;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 移除指定任务（O(1)操作，需要已知节点位置）
     *
     * @param task 要移除的任务
     * @return 是否成功移除
     */
    public boolean removeTask(TimerTask task) {
        if (task == null) {
            return false;
        }
        lock.lock();
        try {
            // 检查任务是否在当前槽位
            TimerTask node = findTask(task.getTaskId());
            if (node == null) {
                return false;
            }

            // 从链表中移除
            if (node.getPrev() != null) {
                node.getPrev().setNext(node.getNext());
            } else {
                // 是头节点
                head = node.getNext();
            }

            if (node.getNext() != null) {
                node.getNext().setPrev(node.getPrev());
            } else {
                // 是尾节点
                tail = node.getPrev();
            }

            // 清理引用
            node.setPrev(null);
            node.setNext(null);
            size--;
            return true;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 根据任务ID查找任务
     *
     * @param taskId 任务ID
     * @return 找到的任务，如果未找到返回null
     */
    public TimerTask findTask(long taskId) {
        lock.lock();
        try {
            TimerTask current = head;
            while (current != null) {
                if (current.getTaskId() == taskId) {
                    return current;
                }
                current = current.getNext();
            }
            return null;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 获取所有任务（不移除）
     *
     * @return 任务列表
     */
    public List<TimerTask> getAllTasks() {
        lock.lock();
        try {
            List<TimerTask> tasks = new ArrayList<>(size);
            TimerTask current = head;
            while (current != null) {
                tasks.add(current);
                current = current.getNext();
            }
            return tasks;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 取出并清空所有任务（用于槽位到期时执行）
     * 原子操作：将当前链表整体取出，然后清空槽位
     *
     * @return 取出的任务列表
     */
    public List<TimerTask> drainAllTasks() {
        lock.lock();
        try {
            List<TimerTask> tasks = new ArrayList<>(size);
            TimerTask current = head;
            while (current != null) {
                TimerTask next = current.getNext();
                current.setNext(null);
                current.setPrev(null);
                tasks.add(current);
                current = next;
            }
            // 清空槽位
            head = null;
            tail = null;
            size = 0;
            return tasks;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 判断槽位是否为空
     *
     * @return 是否为空
     */
    public boolean isEmpty() {
        return size == 0;
    }

    /**
     * 获取槽位任务数量
     *
     * @return 任务数量
     */
    public int size() {
        return size;
    }

    /**
     * 获取槽位索引
     *
     * @return 槽位索引
     */
    public int getIndex() {
        return index;
    }

    @Override
    public String toString() {
        return "TimeWheelSlot{" +
                "index=" + index +
                ", size=" + size +
                '}';
    }
}
