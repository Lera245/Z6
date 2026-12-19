import java.util.concurrent.atomic.AtomicInteger;

/**
 * Лаунчер
 */

public class Main {
    public static void main(String[] args) throws InterruptedException {
        // Порядок вывода имён потоков каждый раз разный: планировщик ОС сам решает, кто побежит первым
        RandomRunExample.example();
        // Потоки стартуют в произвольном порядке, но завершают работу строго по номерам
        SeriesRunExample.example();
        // Два потока увеличивают один счётчик; здесь важна синхронизация
        (new InterferenceExample()).example();
    }
}

/**
 * Счетчик
 *
 */

class StateObject {
    private int i;

    // synchronized захватывает монитор объекта (this): пока один поток внутри, другой ждёт. i++ — не атомарная операция (чтение -> +1 -> запись),
    // без synchronized потоки перезаписывали бы результаты друг друга
    synchronized void increment(){
        i++;
    }

    // Геттер не synchronized: безопасно только потому, что вызывается после join(), который гарантирует видимость изменений (happens-before).
    // Если читать во время работы потоков, значение может быть устаревшим
    public int getI(){
        return i;
    }
}

/**
 * Запуск потоков по порядку
 */

class SeriesRunExample extends Thread {
    // static: общий для всех потоков номер того, кому сейчас разрешено работать.
    // Читается и меняется только внутри synchronized(waitObject), поэтому гонки нет
    private static int currentMax = 1;
    private int mainId;
    // Общий монитор: на нём и синхронизируемся, и вызываем wait/notifyAll.
    // Все потоки обязаны использовать ОДИН И ТОТ ЖЕ объект
    private final Object waitObject;

    private SeriesRunExample(int mainId, Object waitObject) {
        this.mainId = mainId;
        this.waitObject = waitObject;
    }

    public static void example(){
        Object waitObject = new Object();
        for (int i = currentMax; i < 10; ++i) {
            Thread thread = new SeriesRunExample(i, waitObject);
            // start() создаёт новый поток и вызывает в нём run();
            thread.start();
        }
    }

    public void run() {
        System.out.println("Стартовал поток " + mainId);
        //запускаются в беспорядке
        synchronized (waitObject){
            // wait() ОБЯЗАТЕЛЬНО в цикле while, а не if: после пробуждения нужно
            // перепроверить условие (бывают ложные пробуждения, а notifyAll будит всех,
            // хотя очередь подошла только одному)
            while (mainId > currentMax){
                try {
                    // wait() отпускает монитор и усыпляет поток до notify/notifyAll
                    // Вызывать можно только внутри synchronized по тому же объекту
                    waitObject.wait();
                    System.out.println("После wait'a " + mainId);
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }
            currentMax++; //сюда проходят по порядку
            System.out.println("Отработал поток " + mainId);
            // notifyAll, а не notify: нужно разбудить всех, т.к. неизвестно, какой именно
            // из ждущих потоков следующий по номеру. notify мог бы разбудить не того,
            // и программа зависла бы
            waitObject.notifyAll();
        }
    }
}

/**
 * Запуск потоков в произвольном порядке
 */
class RandomRunExample extends Thread {
    public void run(){
        System.out.println(Thread.currentThread().getName());
    }

    public static void example(){
        for (int i = 0; i < 10; i++) {
            Thread thread = new RandomRunExample();
            thread.start();
        }
    }
}

/**
 * Пример совместного использования ресурсов
 */

/**
 * Класс для инкрементирования переменной
 */

class InterferenceThread extends Thread {
    private final InterferenceExample checker;
    private final StateObject stateObject;

    InterferenceThread(InterferenceExample checker, StateObject stateObject) {
        this.checker = checker;
        this.stateObject = stateObject;
    }

    public void run() {
        // Оба потока крутятся, пока общий счётчик попыток не превысит лимит
        while (!checker.stop()) {
            stateObject.increment();
        }

    }
}

class InterferenceExample {
    private static final int HUNDRED_MILLION = 100000000;
    // AtomicInteger: incrementAndGet() атомарный, поэтому два потока никогда не получат одно и то же значение
    private AtomicInteger counter = new AtomicInteger();
    private StateObject stateObject = new StateObject();

    // Ровно HUNDRED_MILLION вызовов вернут false (т.е. дадут сделать increment), поэтому итог должен быть точно равен HUNDRED_MILLION
    boolean stop() {
        return counter.incrementAndGet() > HUNDRED_MILLION;
    }

    public void example() throws InterruptedException {
        InterferenceThread thread1 = new InterferenceThread(this, stateObject);
        InterferenceThread thread2 = new InterferenceThread(this, stateObject);
        thread1.start();
        thread2.start();
        // join() блокирует main, пока поток не завершится; без него результат печатался бы до окончания подсчёта
        thread1.join();
        thread2.join();
        System.out.println("Expected: " + HUNDRED_MILLION);
        // Если убрать synchronized в StateObject.increment(), Result будет меньше Expected из-за гонки данных — в этом и суть демонстрации
        System.out.println("Result: " + stateObject.getI());
    }
}