package org.elge.spaceup.core.processor;

/**
 * Generic contract for all data processors.
 * Transforms input data into output data using domain algorithms.
 * 
 * @param <I> Input type
 * @param <O> Output type
 * @author Expert Architecture
 */
public interface DataProcessor<I, O> {
    
    /**
     * Processes the input data.
     * 
     * @param input data to process
     * @return processed output
     * @throws ProcessingException if processing fails
     */
    O process(I input) throws ProcessingException;
    
    /**
     * Gets a description of this processor.
     * 
     * @return processor name/description
     */
    String getProcessorName();
}
