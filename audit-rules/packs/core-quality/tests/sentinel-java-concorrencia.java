// Casos de teste de sentinel-java-concorrencia.yml
class Concorrencia {
    void registraESegue() {
        // ruleid: sentinel-cert-interrupted-engolida
        try { Thread.sleep(10); } catch (InterruptedException e) { LOG.warn("acordou"); }
    }

    void guardaAMensagem(Process processo) {
        // ruleid: sentinel-cert-interrupted-engolida
        try {
            processo.waitFor();
        } catch (InterruptedException e) {
            erro = e.getMessage();
            if (processo != null) {
                processo.destroy();
            }
        }
    }

    void multiCatch(Future<?> f) {
        // ruleid: sentinel-cert-interrupted-engolida
        try { f.get(); } catch (InterruptedException | ExecutionException e) { LOG.warn("falhou", e); }
    }

    void outroCatchDepois(Process processo) {
        // ruleid: sentinel-cert-interrupted-engolida
        try {
            processo.waitFor();
        } catch (InterruptedException e) {
            resultado.marcarInterrompido();
        } catch (Throwable t) {
            LOG.error("falhou", t);
        }
    }

    void comFinally(Lock trava) {
        // ruleid: sentinel-cert-interrupted-engolida
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            LOG.warn("acordou", e);
        } finally {
            trava.unlock();
        }
    }

    void restauraComOutroCatch() {
        // ok: sentinel-cert-interrupted-engolida
        try {
            servico.chamar();
        } catch (IOException e) {
            LOG.warn("rede", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void restaura() {
        // ok: sentinel-cert-interrupted-engolida
        try { Thread.sleep(10); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    void restauraDentroDoIf(boolean parar) {
        // ok: sentinel-cert-interrupted-engolida
        try { Thread.sleep(10); } catch (InterruptedException e) { if (parar) { Thread.currentThread().interrupt(); } }
    }

    void propaga() {
        // ok: sentinel-cert-interrupted-engolida
        try { Thread.sleep(10); } catch (InterruptedException e) { throw new IllegalStateException(e); }
    }

    void vazioJaEDaRegraDeCatchVazio() {
        // ok: sentinel-cert-interrupted-engolida
        try { Thread.sleep(10); } catch (InterruptedException e) {}
    }
}
